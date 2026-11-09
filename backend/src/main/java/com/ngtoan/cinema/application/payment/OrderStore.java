package com.ngtoan.cinema.application.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface OrderStore {
    record Header(String id,String bookingCode,String title,String posterUrl,String room,Instant startAt,
                  String bookingStatus,String paymentStatus,String refundStatus,BigDecimal total,boolean legacyMetadata,Instant endAt) {}
    record Seat(String code,String type,BigDecimal price,String ticketStatus) {}
    record Food(String name,int quantity,BigDecimal price) {}
    record Slice(List<Header> items,long total) {}
    Slice page(long owner,String tab,int page,int size,Instant now);
    Header header(long owner,long booking);
    void seats(List<String> bookings,java.util.Map<String,List<Seat>> target);
    List<Food> foods(long booking);
}
