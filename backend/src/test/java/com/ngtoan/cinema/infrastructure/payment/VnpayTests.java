package com.ngtoan.cinema.infrastructure.payment;

import com.ngtoan.cinema.application.payment.PaymentStore.Attempt;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class VnpayTests {
    private final Vnpay gateway=new Vnpay("sandbox","FIXTURE1","fixture-query-key",
        URI.create("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html"),
        URI.create("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction"),
        "http://localhost:5173/payment/vnpay/return","127.0.0.1");

    @Test void paySignsEncodedReturnAndUsesVietnamTime() throws Exception {
        var at=LocalDateTime.of(2026,11,4,10,0);
        String ref="0123456789abcdef0123456789abcdef";
        String url=gateway.link(new Attempt(1,42,ref,new BigDecimal("190000.00"),"PENDING",at,"127.0.0.1",0,1,0L),at.plusMinutes(5));
        String[] parts=URI.create(url).getRawQuery().split("&vnp_SecureHash=");
        assertThat(parts[0]).contains("vnp_Amount=19000000","vnp_CreateDate=20261104170000","vnp_ExpireDate=20261104170500",
            "vnp_ReturnUrl=http%3A%2F%2Flocalhost%3A5173%2Fpayment%2Fvnpay%2Freturn%3ForderId%3D42");
        assertThat(parts[1]).isEqualTo(sign(parts[0]));
    }

    @Test void queryResponseRequiresOrderedSignatureMerchantAndPaymentType() throws Exception {
        String ref="0123456789abcdef0123456789abcdef";
        var fields=new HashMap<>(Map.ofEntries(Map.entry("vnp_ResponseId","abc"),Map.entry("vnp_Command","querydr"),
            Map.entry("vnp_ResponseCode","00"),Map.entry("vnp_Message","OK"),Map.entry("vnp_TmnCode","FIXTURE1"),
            Map.entry("vnp_TxnRef",ref),Map.entry("vnp_Amount","19000000"),Map.entry("vnp_BankCode","NCB"),
            Map.entry("vnp_PayDate","20261104170000"),Map.entry("vnp_TransactionNo","123"),Map.entry("vnp_TransactionType","01"),
            Map.entry("vnp_TransactionStatus","00"),Map.entry("vnp_OrderInfo","Cinema")));
        fields.put("vnp_SecureHash",sign("abc|querydr|00|OK|FIXTURE1|"+ref+"|19000000|NCB|20261104170000|123|01|00|Cinema||"));
        assertThat(gateway.verifiedQuery(ref,fields)).isTrue();
        fields.put("vnp_Amount","1");
        assertThat(gateway.verifiedQuery(ref,fields)).isFalse();
    }

    private static String sign(String text) throws Exception {
        var mac=Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec("fixture-query-key".getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }
}
