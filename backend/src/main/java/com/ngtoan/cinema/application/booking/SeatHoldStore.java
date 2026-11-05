package com.ngtoan.cinema.application.booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface SeatHoldStore {
    record Show(long id, String title, String room, LocalDateTime start, boolean open, String version) {}
    record Seat(long id, Long second, String code, String row, int number, String type, BigDecimal price,
                String status, Long holder, LocalDateTime expiry) {}
    record Hold(long id, long owner, long show, LocalDateTime expiry, int generation, String status, BigDecimal total) {}
    record Retry(byte[] hash, long booking) {}

    Show show(long id);
    void prices(Long show, LocalDateTime futureFrom);
    void inventory(long show);
    List<Seat> seats(long show);
    Hold hold(long id);
    Hold active(long owner, long show, LocalDateTime now);
    List<Long> selection(long booking);
    List<Hold> expired(LocalDateTime now, Long show);
    long create(long owner, long show, BigDecimal total, LocalDateTime now, LocalDateTime expires);
    void replace(Hold hold, BigDecimal total);
    void reserve(Hold hold, Seat seat);
    void release(Hold hold);
    void finish(Hold hold, boolean expired, LocalDateTime now);
    boolean paymentStarted(long booking);
    Retry retry(long owner, UUID key);
    void remember(long owner, UUID key, byte[] hash, long booking);
}
