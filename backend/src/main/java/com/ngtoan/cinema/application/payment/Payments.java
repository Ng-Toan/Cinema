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
    public record Request(Integer generation,String revision) {}
    public record Checkout(String url) {}
    public record View(String id,String title,Instant startAt,String state,boolean canPay,boolean paymentEnabled,
                       String refundState,int generation,String revision,BigDecimal ticketTotal,BigDecimal foodTotal,BigDecimal total,
                       List<PaymentStore.Ticket> tickets) {}
    private final PaymentStore store;
    private final SeatHoldStore holds;
    private final FoodStore foods;
    private final ShowtimeStore schedule;
    private final PaymentGateway gateway;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    public Payments(PaymentStore store, SeatHoldStore holds, FoodStore foods, ShowtimeStore schedule, PaymentGateway gateway,
                    Clock clock,PlatformTransactionManager manager,ApplicationEventPublisher events) {
        this.store=store; this.holds=holds; this.foods=foods; this.schedule=schedule; this.gateway=gateway;
        this.clock=clock; this.tx=new TransactionTemplate(manager); this.events=events;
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
                return new Checkout(gateway.link(attempt,hold.expiry()));
            if (store.unresolved(booking)) throw failure(409,"payment_checking","Đang kiểm tra giao dịch hiện có.");
            if (hold.total().compareTo(BigDecimal.valueOf(5000))<0 ||
                hold.total().movePointRight(2).compareTo(new BigDecimal("999999999999"))>0 ||
                hold.total().stripTrailingZeros().scale()>0)
                throw failure(400,"payment_amount","Số tiền không nằm trong giới hạn thanh toán VNPAY.");
            String address=ip!=null && ip.matches("[0-9a-fA-F:.]{2,45}")?ip:"127.0.0.1";
            attempt=store.create(booking,UUID.randomUUID().toString().replace("-",""),hold.total(),now,address,hold.generation(),foods.revision(booking));
            events.publishEvent(new SeatHolds.Changed(hold.show()));
            return new Checkout(gateway.link(attempt,hold.expiry()));
        });
    }

    public List<PaymentStore.OrderCard> list(long owner) { return store.orders(owner); }

    public View view(long owner,long booking) {
        return tx.execute(status->{
            schedule.lockSchedule();
            var hold=owned(owner,booking);
            var show=holds.show(hold.show());
            var attempt=store.latest(booking);
            String refund=store.refundState(booking);
            var now=now();
            String state="CONFIRMED".equals(hold.status())?"CONFIRMED":refund!=null?"LATE_PAYMENT":
                attempt!=null && Set.of("UNKNOWN","PENDING").contains(attempt.status())?"CHECKING":
                active(hold,now) && attempt==null?"READY":"FAILED";
            BigDecimal tickets=foods.ticketTotal(booking);
            return new View(Long.toString(booking),show.title(),show.start().toInstant(ZoneOffset.UTC),state,
                gateway.enabled() && active(hold,now) && !store.unresolved(booking),gateway.enabled(),
                refund,hold.generation(),Long.toString(foods.revision(booking)),tickets,hold.total().subtract(tickets),hold.total(),store.tickets(booking));
        });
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
            if ("CONFIRMED".equals(hold.status())) store.refund(attempt,"EXCESS_PAYMENT");
            else if (active(hold,now) && hold.total().compareTo(attempt.amount())==0 && Objects.equals(hold.generation(),attempt.generation()) && Objects.equals(foods.revision(hold.id()),attempt.revision()) && store.seatsIntact(hold,now)) {
                store.confirm(hold,now);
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

    @Scheduled(fixedDelay=30000)
    public void reconcile() {
        if (!gateway.enabled()) return;
        var claimed=tx.execute(status->{
            schedule.lockSchedule();
            var now=now();
            var due=store.due(now);
            for (var attempt:due) {
                int count=attempt.checks()+1;
                store.check(attempt,now,count>=5?null:now.plusMinutes(1L<<count));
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
