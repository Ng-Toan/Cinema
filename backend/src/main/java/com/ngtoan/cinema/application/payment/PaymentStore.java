package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.booking.SeatHoldStore.Hold;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.List;

public interface PaymentStore {
    record Attempt(long id, long booking, String reference, BigDecimal amount, String status,
                   LocalDateTime created, String ip, int checks, Integer generation, Long revision,
                   String payDate, String payMerchant) {
        public Attempt(long id,long booking,String reference,BigDecimal amount,String status,LocalDateTime created,
                       String ip,int checks,Integer generation,Long revision) {
            this(id,booking,reference,amount,status,created,ip,checks,generation,revision,null,null);
        }
    }
    record Ticket(String code, String seat, String status) {}
    record OrderCard(String id, String title, Instant startAt, String status) {}
    Attempt find(String reference);
    Attempt latest(long booking);
    void captureCheckout(long payment,String reference,String date,String merchant);
    boolean unresolved(long booking);
    Attempt create(long booking, String reference, BigDecimal amount, LocalDateTime now, String ip, int generation, long revision);
    List<Attempt> due(LocalDateTime now);
    boolean claimManualCheck(long id, LocalDateTime now);
    void check(Attempt attempt, LocalDateTime now, LocalDateTime next);
    void result(long id, boolean success, String providerRef, LocalDateTime now);
    boolean seatsIntact(Hold hold, LocalDateTime now);
    void confirm(Hold hold, Attempt attempt, LocalDateTime now);
    Attempt confirming(long booking);
    void cancel(Hold hold, LocalDateTime now);
    RefundStore.Refund cancellation(long booking);
    void refund(Attempt attempt, String reason);
    String refundState(long booking);
    List<Ticket> tickets(long booking);
    List<OrderCard> orders(long owner);
}
