package com.ngtoan.cinema.application.chat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Read-only port for public showtime ticket pricing lookups used by the assistant. */
public interface AssistantDataStore {
    record SeatPrice(String seatType, BigDecimal unitPrice) {}

    Map<Long, List<SeatPrice>> publicShowtimePrices(List<Long> showtimeIds);
}
