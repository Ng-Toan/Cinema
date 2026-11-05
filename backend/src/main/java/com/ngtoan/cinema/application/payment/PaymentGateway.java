package com.ngtoan.cinema.application.payment;

import com.ngtoan.cinema.application.payment.PaymentStore.Attempt;
import java.time.LocalDateTime;
import java.util.Map;

public interface PaymentGateway {
    boolean enabled();
    String link(Attempt attempt, LocalDateTime deadline);
    boolean verifiedIpn(Map<String,String> fields);
    Map<String,String> query(Attempt attempt, LocalDateTime now);
}
