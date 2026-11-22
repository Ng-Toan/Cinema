package com.ngtoan.cinema.application.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface AdminTransactionStore {
    enum Kind { BOOKINGS, TICKETS, PAYMENTS }

    record Row(String id, String bookingId, String bookingCode, String accountId, String customer, String accountStatus,
               String movie, String room, Instant startAt, String code, String status, Instant createdAt,
               BigDecimal amount, String seat, String provider, String providerReference,
               Instant succeededAt, Instant lastCheckedAt, Instant voidedAt) {}
    record Line(String name, String type, int quantity, BigDecimal amount) {}

    List<Row> list(Kind kind, Long id, Long booking, Long account, Long before, int limit);
    List<Line> lines(long booking);
}
