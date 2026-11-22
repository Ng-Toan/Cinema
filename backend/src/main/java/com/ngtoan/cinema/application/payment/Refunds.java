package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import java.time.*;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.ResourceAccessException;

@Service
public class Refunds {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;

    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(Refunds.class);
    private final RefundStore store;
    private final PaymentStore payments;
    private final ShowtimeStore schedule;
    private final PaymentGateway gateway;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final com.ngtoan.cinema.application.notifications.Notifications notifications;
    private final boolean vnpayRefundEnabled;

    public Refunds(RefundStore store, PaymentStore payments, ShowtimeStore schedule, PaymentGateway gateway, Clock clock,
                   PlatformTransactionManager manager,com.ngtoan.cinema.application.notifications.Notifications notifications,
                   @Value("${CINEMA_VNPAY_REFUND_ENABLED:false}") boolean vnpayRefundEnabled) {
        this.store=store;this.notifications=notifications;
        this.payments=payments;
        this.schedule=schedule;
        this.gateway=gateway;
        this.clock=clock;
        this.tx=new TransactionTemplate(manager);
        this.vnpayRefundEnabled=vnpayRefundEnabled;
    }

    public List<RefundStore.Refund> list(Long booking) { return store.list(booking); }
    public List<RefundStore.Refund> list(Long booking,Long account,Long before) { return store.list(booking,account,before); }
    public record Detail(RefundStore.Refund refund, List<RefundStore.History> attempts, List<PaymentStore.Ticket> tickets,
                         Instant serverNow,boolean automaticProcessingEnabled,boolean manualConfirmationEnabled) {}
    public Detail detail(long id) {
        var refund=store.get(id);
        if (refund==null) throw new Movies.Failure(404,"refund_missing","Không tìm thấy khoản hoàn.");
        return new Detail(refund,store.history(id),payments.tickets(Long.parseLong(refund.booking())),clock.instant(),
            vnpayRefundEnabled && gateway.automaticProcessingEnabled(), !vnpayRefundEnabled);
    }

    public Detail confirmManually(long id, long adminId) {
        if (vnpayRefundEnabled) throw new Movies.Failure(409,"refund_manual_disabled",
            "Xác nhận thủ công đang tắt vì Cinema đang dùng chế độ hoàn tiền qua VNPAY.");
        tx.executeWithoutResult(status -> {
            schedule.lockSchedule();
            var refund=store.get(id);
            if (refund==null) throw new Movies.Failure(404,"refund_missing","Không tìm thấy khoản hoàn.");
            if ("SUCCEEDED".equals(refund.status())) return;
            var auditBefore=audits.snapshot("Refund",id);
            if (!store.confirmManually(id,now())) throw new Movies.Failure(409,"refund_manual_unavailable",
                "Khoản hoàn đang được xử lý hoặc thông tin khoản thu không khớp. Vui lòng kiểm tra lại.");
            audits.changed(adminId,"REFUND_MANUALLY_CONFIRMED","Refund",id,auditBefore);
            notifications.refundState(id,"SUCCEEDED",0);
        });
        return detail(id);
    }

    public Detail act(long id, String action) {
        var current=detail(id);
        if (!vnpayRefundEnabled) throw new Movies.Failure(409,"refund_vnpay_disabled",
            "Cinema đang dùng chế độ xác nhận hoàn tiền thủ công.");
        if (!gateway.enabled()) throw new Movies.Failure(503,"payment_disabled","VNPAY Sandbox chưa được cấu hình.");
        if("retry".equals(action) && !current.refund().canRetry())
            throw new Movies.Failure(409,"refund_retry_unavailable",
                "Chỉ được thử hoàn lại khi lần trước đã xác minh thất bại và có đầy đủ snapshot PAY gốc.");
        if (!process(id,action)) throw new Movies.Failure(409,"refund_state",
            "Khoản hoàn đang được kiểm tra hoặc vừa kiểm tra trong 30 giây qua. Vui lòng tải lại thời điểm đối soát.");
        return detail(id);
    }

    @Scheduled(fixedDelayString="${cinema.refunds.worker-delay-ms:15000}",
               initialDelayString="${cinema.refunds.worker-delay-ms:15000}")
    public void runDue() {
        if (!vnpayRefundEnabled || !gateway.automaticProcessingEnabled()) return;
        for (long id:store.due(now())) process(id,"auto");
    }

    private boolean process(long id,String action) {
        var work=tx.execute(status->{
            schedule.lockSchedule();
            var before=store.get(id);var claimed=store.claim(id,action,now());
            if(claimed!=null && !"auto".equals(action)) audits.requested("retry".equals(action)?"REFUND_RETRY_REQUESTED":"REFUND_QUERY_REQUESTED","Refund",id,claimed.request()==null?claimed.previousRequest():claimed.request());
            if(claimed!=null && before!=null && "PROCESSING".equals(before.status()) && claimed.request()==null) notifications.refundState(id,"UNKNOWN",claimed.number());
            return claimed;
        });
        if (work==null) return false;
        LOG.info("refund_claim refundId={} attempt={} action={} command={} requestId={} previousRequest={} lease={}",
            id,work.number(),action,work.request()==null?"querydr":"refund",work.request(),work.previousRequest(),work.leaseUntil());
        RefundStore.Result result;
        try {
            result=work.request()==null ? gateway.queryRefund(work,now()) : gateway.sendRefund(work,now());
        } catch (RestClientResponseException error) {
            result=RefundStore.Result.unknown("PROVIDER_HTTP_"+error.getStatusCode().value());
        } catch (ResourceAccessException error) {
            result=RefundStore.Result.unknown("PROVIDER_UNREACHABLE");
        } catch (RestClientException error) {
            result=RefundStore.Result.unknown("RESPONSE_UNREADABLE");
        }
        var verified=result;
        tx.executeWithoutResult(status->{
            schedule.lockSchedule();
            var before=store.get(id);
            store.complete(work,verified,now());
            var current=store.get(id);
            if(before!=null && current!=null && !before.status().equals(current.status())) notifications.refundState(id,current.status(),work.number());
            LOG.info("refund_complete refundId={} attempt={} result={} code={} persistedStatus={}",
                id,work.number(),verified.status(),verified.code(),current==null?"MISSING":current.status());
        });
        return true;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    }
}
