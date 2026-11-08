package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.payment.PaymentStore.Attempt;
import java.time.LocalDateTime;
import java.util.Map;

public interface PaymentGateway {
    boolean enabled();
    default boolean automaticProcessingEnabled() { return enabled(); }
    default RefundStore.Result sendRefund(RefundStore.Work work, LocalDateTime now) { return RefundStore.Result.unknown(); }
    default RefundStore.Result queryRefund(RefundStore.Work work, LocalDateTime now) { return RefundStore.Result.unknown(); }
    String link(Attempt attempt, LocalDateTime deadline);
    boolean verifiedIpn(Map<String,String> fields);
    Map<String,String> query(Attempt attempt, LocalDateTime now);
}
