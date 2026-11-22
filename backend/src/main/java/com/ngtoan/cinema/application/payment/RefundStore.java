package com.ngtoan.cinema.application.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public interface RefundStore {
    record Refund(String id, String booking, String payment, String reference, String reason, String status,
                  BigDecimal amount, Instant succeededAt, String bookingStatus, String paymentStatus,
                  String paymentReference, boolean canRetry, String customer, Instant createdAt, String accountId,
                  Instant reconcileAvailableAt, Instant nextCheckAt, Instant lastCheckedAt) {}
    record History(int number, String result, Instant requestedAt, String response, String providerReference) {}
    record Work(long id, int number, String request, String reference, BigDecimal amount,
                String originalTransaction, LocalDateTime paymentCreated, String providerReference, String previousRequest,
                LocalDateTime leaseUntil,String paymentDate,String paymentMerchant) {
        public Work(long id,int number,String request,String reference,BigDecimal amount,String originalTransaction,
                    LocalDateTime paymentCreated,String providerReference,String previousRequest,LocalDateTime leaseUntil) {
            this(id,number,request,reference,amount,originalTransaction,paymentCreated,providerReference,previousRequest,leaseUntil,null,null);
        }
    }
    record Result(String status, String code, String providerReference) {
        public static Result unknown() { return new Result("UNKNOWN", null, null); }
        public static Result unknown(String code) { return new Result("UNKNOWN", code, null); }
    }
    default List<Refund> list(Long booking) { return list(booking,null,null); }
    List<Refund> list(Long booking,Long account,Long before);
    List<History> history(long id);
    Refund get(long id);
    Refund cancellation(long booking);
    boolean confirmManually(long id, LocalDateTime now);
    List<Long> due(LocalDateTime now);
    Work claim(long id, String action, LocalDateTime now);
    void complete(Work work, Result result, LocalDateTime now);
}
