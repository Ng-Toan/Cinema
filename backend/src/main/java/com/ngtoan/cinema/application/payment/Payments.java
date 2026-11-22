package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.booking.SeatHoldStore;
import com.ngtoan.cinema.application.booking.SeatHolds;
import com.ngtoan.cinema.application.food.FoodStore;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class Payments {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;

    public record Request(Integer generation,String revision) {}
    public record Checkout(String url) {}
    public record Cancellation(String id,BigDecimal amount,String status,Instant succeededAt) {
        static Cancellation from(RefundStore.Refund refund) {
            return refund==null?null:new Cancellation(refund.id(),refund.amount(),refund.status(),refund.succeededAt());
        }
    }
    public record View(String id,String title,Instant startAt,String state,boolean canPay,boolean paymentEnabled,
                       String refundState,boolean canCancel,Cancellation cancellation,int generation,String revision,BigDecimal ticketTotal,BigDecimal foodTotal,BigDecimal total,
                       List<PaymentStore.Ticket> tickets,boolean automaticProcessingEnabled,Orders.Presentation presentation) {}
    private final PaymentStore store;
    private final SeatHoldStore holds;
    private final FoodStore foods;
    private final ShowtimeStore schedule;
    private final PaymentGateway gateway;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final Orders orders;
    private final com.ngtoan.cinema.application.notifications.Notifications notifications;

    public Payments(PaymentStore store, SeatHoldStore holds, FoodStore foods, ShowtimeStore schedule, PaymentGateway gateway,
                    Clock clock,PlatformTransactionManager manager,ApplicationEventPublisher events,Orders orders,com.ngtoan.cinema.application.notifications.Notifications notifications) {
        this.store=store; this.holds=holds; this.foods=foods; this.schedule=schedule; this.gateway=gateway;
        this.clock=clock; this.tx=new TransactionTemplate(manager); this.events=events;this.orders=orders;this.notifications=notifications;
    }

    public Checkout start(long owner,long booking,Request request,String ip) {
        return tx.execute(status->{
            schedule.lockSchedule();
            var hold=owned(owner,booking);
            var now=now();
            if (!gateway.enabled()) throw failure(503,"payment_disabled","VNPAY Sandbox chưa được cấu hình.");
            if (!active(hold,now) || !hold.expiry().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).isAfter(now) ||
                !store.seatsIntact(hold,now)) throw failure(409,"hold_expired","Ghế không còn được giữ. Vui lòng chọn lại.");
            if (!Objects.equals(request.generation(),hold.generation()) ||
                !Long.toString(foods.revision(booking)).equals(request.revision()))
                throw failure(409,"payment_snapshot_changed","Đơn vừa thay đổi. Vui lòng kiểm tra lại tiền vé và tiền món.");
            var attempt=store.latest(booking);
            if (attempt!=null && "PENDING".equals(attempt.status()))
                return checkout(attempt,hold.expiry());
            if (store.unresolved(booking)) throw failure(409,"payment_checking","Đang kiểm tra giao dịch hiện có.");
            if (hold.total().compareTo(BigDecimal.valueOf(5000))<0 ||
                hold.total().movePointRight(2).compareTo(new BigDecimal("999999999999"))>0 ||
                hold.total().stripTrailingZeros().scale()>0)
                throw failure(400,"payment_amount","Số tiền không nằm trong giới hạn thanh toán VNPAY.");
            String address=ip!=null && ip.matches("[0-9a-fA-F:.]{2,45}")?ip:"127.0.0.1";
            attempt=store.create(booking,UUID.randomUUID().toString().replace("-",""),hold.total(),now,address,hold.generation(),foods.revision(booking));
            events.publishEvent(new SeatHolds.Changed(hold.show()));
            return checkout(attempt,hold.expiry());
        });
    }

    private Checkout checkout(PaymentStore.Attempt attempt,LocalDateTime expiry) {
        String url=gateway.link(attempt,expiry);
        var values=new HashMap<String,String>();
        for(String part:java.net.URI.create(url).getRawQuery().split("&")) {
            String[] pair=part.split("=",2);
            if(pair.length==2) values.put(pair[0],java.net.URLDecoder.decode(pair[1],java.nio.charset.StandardCharsets.UTF_8));
        }
        store.captureCheckout(attempt.id(),values.get("vnp_TxnRef"),values.get("vnp_CreateDate"),values.get("vnp_TmnCode"));
        return new Checkout(url);
    }

    public View view(long owner,long booking) {
        return tx.execute(status->{
            schedule.lockSchedule();
            var hold=owned(owner,booking);
            var show=holds.show(hold.show());
            var attempt=store.latest(booking);
            String refund=store.refundState(booking);
            var now=now();
            var cancellation=store.cancellation(booking);
            String state="CANCELLED".equals(hold.status()) && cancellation!=null?"CANCELLED":"CONFIRMED".equals(hold.status())?"CONFIRMED":refund!=null?"LATE_PAYMENT":
                attempt!=null && Set.of("UNKNOWN","PENDING").contains(attempt.status())?"CHECKING":
                active(hold,now) && attempt==null?"READY":"FAILED";
            BigDecimal tickets=foods.ticketTotal(booking);
            var presentation=orders.detail(owner,booking);
            return new View(Long.toString(booking),presentation.info().title(),presentation.info().startAt(),state,
                gateway.enabled() && active(hold,now) && !store.unresolved(booking),gateway.enabled(),
                cancellation==null?refund:cancellation.status(),
                canCancel(hold,show.start(),now),Cancellation.from(cancellation),hold.generation(),Long.toString(foods.revision(booking)),tickets,hold.total().subtract(tickets),hold.total(),store.tickets(booking),gateway.automaticProcessingEnabled(),presentation);
        });
    }

    private record CancelDecision(Cancellation value,Movies.Failure rejected) {}
    public Cancellation cancel(long owner,long booking) {
        var decision=tx.execute(status->{
            schedule.lockSchedule();
            var hold=owned(owner,booking);
            var existing=store.cancellation(booking);
            if (existing!=null && "CANCELLED".equals(hold.status())) return new CancelDecision(Cancellation.from(existing),null);
            var now=now();
            if (!canCancel(hold,holds.show(hold.show()).start(),now)) {
                var rejected=failure(409,"cancel_unavailable","Chỉ có thể hủy đơn đã xác nhận trước giờ chiếu ít nhất 60 phút.");
                notifications.cancelRejected(booking,rejected.code,rejected.getMessage());
                return new CancelDecision(null,rejected);
            }
            var payment=store.confirming(booking);
            if (payment==null || !"SUCCEEDED".equals(payment.status()) || payment.amount().compareTo(hold.total())!=0) {
                var rejected=failure(409,"cancel_payment_missing","Không xác định được khoản thanh toán của đơn.");
                notifications.cancelRejected(booking,rejected.code,rejected.getMessage());
                return new CancelDecision(null,rejected);
            }
            store.cancel(hold,now);
            store.refund(payment,"CUSTOMER_CANCEL");
            notifications.cancelled(booking);
            events.publishEvent(new SeatHolds.Changed(hold.show()));
            return new CancelDecision(Cancellation.from(store.cancellation(booking)),null);
        });
        // The rejected decision and its inbox/outbox are durable; booking/tickets remain untouched.
        if(decision.rejected()!=null)throw decision.rejected();
        return decision.value();
    }

    private static boolean canCancel(SeatHoldStore.Hold hold,LocalDateTime start,LocalDateTime now) {
        return "CONFIRMED".equals(hold.status()) && !now.isAfter(start.minusMinutes(60));
    }

    public String ipn(Map<String,String> fields) {
        if (!gateway.verifiedIpn(fields)) return "97";
        return apply(fields,false);
    }

    private String apply(Map<String,String> fields,boolean query) {
        String reference=fields.getOrDefault("vnp_TxnRef","");
        if (!reference.matches("[a-f0-9]{32}")) return "01";
        return tx.execute(status->{
            schedule.lockSchedule();
            var attempt=store.find(reference);
            if (attempt==null) return "01";
            String amount=fields.getOrDefault("vnp_Amount","");
            if (!amount.matches("[0-9]{1,12}") ||
                new BigDecimal(amount).compareTo(attempt.amount().movePointRight(2))!=0) return "04";
            if ("SUCCEEDED".equals(attempt.status())) return "02";
            String response=fields.get("vnp_ResponseCode"), state=fields.get("vnp_TransactionStatus");
            boolean success="00".equals(response) && "00".equals(state);
            boolean failed="02".equals(state) && (query || (response!=null && response.matches("[0-9]{2}") && !"00".equals(response)));
            if ("FAILED".equals(attempt.status()) && !success) return "02";
            if (!success && !failed) return "99";
            String provider=fields.getOrDefault("vnp_TransactionNo","");
            if (success && (!provider.matches("[0-9]{1,15}") || new BigDecimal(provider).signum()==0)) return "99";
            var now=now();
            store.result(attempt.id(),success,success?provider:null,now);
            if (!success) return "00";
            var hold=holds.hold(attempt.booking());
            if (store.confirming(hold.id())!=null) store.refund(attempt,"EXCESS_PAYMENT");
            else if (active(hold,now) && hold.total().compareTo(attempt.amount())==0 && Objects.equals(hold.generation(),attempt.generation()) && Objects.equals(foods.revision(hold.id()),attempt.revision()) && store.seatsIntact(hold,now)) {
                store.confirm(hold,attempt,now);
                notifications.confirmed(hold.id());
            } else {
                store.refund(attempt,"LATE_PAYMENT");
                if ("PENDING_PAYMENT".equals(hold.status())) {
                    holds.finish(hold,true,now);
                    events.publishEvent(new SeatHolds.Changed(hold.show()));
                }
            }
            return "00";
        });
    }

    public void reconcileOne(String reference) {
        if (!gateway.enabled()) throw failure(503,"payment_disabled","VNPAY Sandbox chưa được cấu hình.");
        var attempt=tx.execute(status->{
            schedule.lockSchedule();
            var payment=store.find(reference);
            if (payment==null) throw failure(404,"payment_missing","Không tìm thấy giao dịch VNPAY.");
            if (!Set.of("PENDING","UNKNOWN").contains(payment.status()))
                throw failure(409,"payment_state","Giao dịch đã có kết quả.");
            var now=now();
            var auditBefore=audits.snapshot("PaymentAttempt",payment.id());
            if (!store.claimManualCheck(payment.id(),now))
                throw failure(409,"payment_checking","Giao dịch vừa được kiểm tra. Vui lòng thử lại sau.");
            audits.requested("PAYMENT_QUERY_REQUESTED","PaymentAttempt",payment.id(),reference);
            audits.changed(null,"PAYMENT_UNKNOWN","PaymentAttempt",payment.id(),auditBefore);
            if (!"UNKNOWN".equals(payment.status())) notifications.paymentChecking(payment.id(),payment.booking(),payment.checks()+1);
            return payment;
        });
        try {
            var fields=gateway.query(attempt,now());
            if (!fields.isEmpty()) apply(fields,true);
        } catch (org.springframework.web.client.RestClientException ignored) {
            // UNKNOWN stays visible until a verified query or IPN arrives.
        }
    }

    @Scheduled(fixedDelayString="${cinema.payments.worker-delay-ms:30000}",
               initialDelayString="${cinema.payments.worker-delay-ms:30000}")
    public void reconcile() {
        if (!gateway.automaticProcessingEnabled()) return;
        var claimed=tx.execute(status->{
            schedule.lockSchedule();
            var now=now();
            var due=store.due(now);
            for (var attempt:due) {
                int count=attempt.checks()+1;
                store.check(attempt,now,count>=5?null:now.plusMinutes(1L<<count));
                if (!"UNKNOWN".equals(attempt.status())) notifications.paymentChecking(attempt.id(),attempt.booking(),count);
            }
            return due;
        });
        for (var attempt:claimed) {
            Map<String,String> fields;
            try { fields=gateway.query(attempt,now()); }
            catch (org.springframework.web.client.RestClientException ignored) { continue; }
            if (!fields.isEmpty()) apply(fields,true);
        }
    }

    private SeatHoldStore.Hold owned(long owner,long booking) {
        var hold=holds.hold(booking);
        if (hold==null || hold.owner()!=owner) throw failure(404,"booking_missing","Không tìm thấy đơn.");
        return hold;
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC); }
    private static boolean active(SeatHoldStore.Hold hold,LocalDateTime now) {
        return "PENDING_PAYMENT".equals(hold.status()) && hold.expiry().isAfter(now);
    }
    private static Movies.Failure failure(int status,String code,String message) { return new Movies.Failure(status,code,message); }
}
