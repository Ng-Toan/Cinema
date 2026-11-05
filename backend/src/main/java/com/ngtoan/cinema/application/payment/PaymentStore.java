package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.booking.SeatHoldStore.Hold;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.List;

public interface PaymentStore {
    record Attempt(long id, long booking, String reference, BigDecimal amount, String status,
                   LocalDateTime created, String ip, int checks, Integer generation, Long revision) {}
    record Ticket(String code, String seat, String status) {}
    record OrderCard(String id, String title, Instant startAt, String status) {}
    Attempt find(String reference);
    Attempt latest(long booking);
    boolean unresolved(long booking);
    Attempt create(long booking, String reference, BigDecimal amount, LocalDateTime now, String ip, int generation, long revision);
    List<Attempt> due(LocalDateTime now);
    void check(Attempt attempt, LocalDateTime now, LocalDateTime next);
    void result(long id, boolean success, String providerRef, LocalDateTime now);
    boolean seatsIntact(Hold hold, LocalDateTime now);
    void confirm(Hold hold, LocalDateTime now);
    void refund(Attempt attempt, String reason);
    String refundState(long booking);
    List<Ticket> tickets(long booking);
    List<OrderCard> orders(long owner);
}
