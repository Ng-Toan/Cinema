package com.ngtoan.cinema.infrastructure.payment;

import com.ngtoan.cinema.application.payment.PaymentStore.Attempt;
import com.ngtoan.cinema.application.payment.RefundStore.Work;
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

    @Test void automaticPauseDoesNotDisableTheConfiguredPaymentGateway() {
        assertThat(gateway.automaticProcessingEnabled()).isTrue();
        org.springframework.test.util.ReflectionTestUtils.setField(gateway,"automaticProcessing",false);
        assertThat(gateway.automaticProcessingEnabled()).isFalse();
        assertThat(gateway.enabled()).isTrue();
    }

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

    @Test void refundQueryRequiresSignedFullRefundAndCorrelatesFailureToTheAttempt() throws Exception {
        String ref="0123456789abcdef0123456789abcdef";
        var work=new Work(42,1,null,ref,new BigDecimal("190000.00"),"123",LocalDateTime.of(2026,11,4,10,0),null,"request1",null);
        var unsigned=Map.of("vnp_ResponseCode","99","vnp_Message","Unexpected error");
        assertThat(gateway.verifiedRefundQuery(work,unsigned).status()).isEqualTo("UNKNOWN");
        assertThat(gateway.verifiedRefundQuery(work,unsigned).code()).isEqualTo("UNVERIFIED_PROVIDER_CODE_99");
        assertThat(gateway.verifiedRefundQuery(work,refundQuery(ref,"01","00","123","Cinema")).status()).isEqualTo("UNKNOWN");
        assertThat(gateway.verifiedRefundQuery(work,refundQuery(ref,"02","05","456","Hoan tien Cinema request1")).status()).isEqualTo("UNKNOWN");
        assertThat(gateway.verifiedRefundQuery(work,refundQuery(ref,"02","09","456","Hoan tien Cinema previous")).status()).isEqualTo("UNKNOWN");
        assertThat(gateway.verifiedRefundQuery(work,refundQuery(ref,"02","09","456","Hoan tien Cinema request1")).status()).isEqualTo("UNKNOWN");
        var known=new Work(42,1,null,ref,work.amount(),"123",work.paymentCreated(),"456","request1",null);
        assertThat(gateway.verifiedRefundQuery(known,refundQuery(ref,"02","09","456","Original payment info")).status()).isEqualTo("FAILED");
        var success=refundQuery(ref,"02","00","456","Cinema");
        assertThat(gateway.verifiedRefundQuery(work,success).status()).isEqualTo("SUCCEEDED");
        var retry=new Work(42,2,null,ref,work.amount(),"123",work.paymentCreated(),null,"request2",null);
        assertThat(gateway.verifiedRefundQuery(retry,success).status()).isEqualTo("UNKNOWN");
        success=refundQuery(ref,"02","00","456","Hoan tien Cinema request1");
        assertThat(gateway.verifiedRefundQuery(work,success).status()).isEqualTo("SUCCEEDED");
        success.put("vnp_Amount","1");
        assertThat(gateway.verifiedRefundQuery(work,success).status()).isEqualTo("UNKNOWN");
    }

    @Test void auditAllowlistDropsSecretsAndUntrustedMultilineContent() {
        var fields=new HashMap<>(Map.of("vnp_RequestId","request1","vnp_ResponseCode","99",
            "vnp_SecureHash","secret-signature","password","secret","vnp_Message","bad\nforged-log"));
        assertThat(Vnpay.safeFields(fields)).containsExactlyInAnyOrderEntriesOf(
            Map.of("vnp_RequestId","request1","vnp_ResponseCode","99"));
    }

    @Test void jsonRequestsSignPipeDelimitedUtf8WithOriginalCreateDateAndMinorUnits() throws Exception {
        String ref="0123456789abcdef0123456789abcdef";
        var created=LocalDateTime.of(2026,11,4,17,30);
        var now=created.plusDays(1);
        var query=gateway.queryRequest(ref,created,now);
        assertThat(query.get("vnp_SecureHash")).isEqualTo(sign(query.get("vnp_RequestId")+
            "|2.1.0|querydr|FIXTURE1|"+ref+"|20261105003000|20261106003000|127.0.0.1|Truy van Cinema "+ref));
        var work=new Work(42,1,"request1",ref,new BigDecimal("410000.00"),"123",created,null,null,null);
        var refund=gateway.refundRequest(work,now);
        assertThat(refund.get("vnp_SecureHash")).isEqualTo(sign("request1|2.1.0|refund|FIXTURE1|02|"+ref+
            "|41000000|123|20261105003000|Cinema|20261106003000|127.0.0.1|Hoan tien Cinema request1"));
        // Independent Python stdlib hmac/hashlib vector; never generated by production code.
        assertThat(refund.get("vnp_SecureHash")).isEqualTo("8d5a0042eb97a6ee3db8bc178e8538ec780134a8cee8e2420f2bd78daf92fc26bb535e3e106e51bc7ee27b5e7f799cc25fa40bf9fdeb86d7e7a0179084dfb6e4");
        assertThat(refund).containsEntry("vnp_Amount","41000000").containsEntry("vnp_TransactionNo","123");
        var response=refundQuery("different","02","00","456","Hoan tien Cinema request1");
        assertThat(gateway.verifiedRefundQuery(work,response).code()).isEqualTo("RESPONSE_MISMATCH");
        response=refundQuery(ref,"02","00","456","Hoan tien Cinema request1");
        response.put("vnp_Amount","1");
        response.put("vnp_SecureHash",sign("abc|querydr|00|OK|FIXTURE1|"+ref+
            "|1|NCB|20261104170000|456|02|00|Hoan tien Cinema request1||"));
        assertThat(gateway.verifiedRefundQuery(work,response).code()).isEqualTo("RESPONSE_MISMATCH");
        response.put("vnp_SecureHash","0".repeat(128));
        assertThat(gateway.verifiedRefundQuery(work,response).status()).isEqualTo("UNKNOWN");
    }

    @Test void http99AndTransportTimeoutNeverConfirmOrResendRefund() throws Exception {
        var builder=org.springframework.web.client.RestClient.builder();
        var server=org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        var client=Vnpay.class.getDeclaredField("client");
        client.setAccessible(true);
        client.set(gateway,builder.build());
        var work=new Work(42,1,"request1","0123456789abcdef0123456789abcdef",new BigDecimal("410000.00"),"123",
            LocalDateTime.of(2026,11,4,10,0),null,null,null,"20261104170000","FIXTURE1");
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.method(org.springframework.http.HttpMethod.POST))
            .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().contentType(org.springframework.http.MediaType.APPLICATION_JSON))
            .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(org.hamcrest.Matchers.containsString("\"vnp_Amount\":\"41000000\"")))
            .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                "{\"vnp_ResponseCode\":\"99\",\"vnp_Message\":\"Unexpected error\"}",org.springframework.http.MediaType.APPLICATION_JSON));
        assertThat(gateway.sendRefund(work,work.paymentCreated().plusDays(1)).code()).isEqualTo("UNVERIFIED_PROVIDER_CODE_99");
        server.verify();
        server.reset();
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.content().string(org.hamcrest.Matchers.containsString("\"vnp_Command\":\"refund\"")))
            .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withException(new java.net.SocketTimeoutException("fixture")));
        assertThatThrownBy(()->gateway.sendRefund(work,work.paymentCreated().plusDays(1)))
            .isInstanceOf(org.springframework.web.client.ResourceAccessException.class);
        server.verify();
    }

    @Test void signedRefundAcceptsOmittedOptionalFieldsButRejectsConflictingValues() throws Exception {
        String ref="0123456789abcdef0123456789abcdef";
        String info="Hoan tien Cinema request1";
        var work=new Work(42,1,"request1",ref,new BigDecimal("190000.00"),"123",
            LocalDateTime.of(2026,11,4,10,0),null,null,null);
        var fields=new HashMap<>(Map.ofEntries(Map.entry("vnp_ResponseId","r1"),Map.entry("vnp_ResponseCode","00"),
            Map.entry("vnp_Message","OK"),Map.entry("vnp_TxnRef",ref),Map.entry("vnp_Amount","19000000"),
            Map.entry("vnp_BankCode","NCB"),Map.entry("vnp_PayDate","20261104170000"),
            Map.entry("vnp_TransactionNo","456"),Map.entry("vnp_TransactionType","02"),
            Map.entry("vnp_TransactionStatus","00"),Map.entry("vnp_OrderInfo",info)));
        fields.put("vnp_SecureHash",sign("r1||00|OK||"+ref+"|19000000|NCB|20261104170000|456|02|00|"+info));
        assertThat(gateway.verifiedRefundResponse(work,fields,info).status()).isEqualTo("SUCCEEDED");
        fields.put("vnp_Command","querydr");
        fields.put("vnp_SecureHash",sign("r1|querydr|00|OK||"+ref+"|19000000|NCB|20261104170000|456|02|00|"+info));
        assertThat(gateway.verifiedRefundResponse(work,fields,info).code()).isEqualTo("RESPONSE_MISMATCH");
        fields.remove("vnp_Command");
        fields.put("vnp_TmnCode","OTHER001");
        fields.put("vnp_SecureHash",sign("r1||00|OK|OTHER001|"+ref+"|19000000|NCB|20261104170000|456|02|00|"+info));
        assertThat(gateway.verifiedRefundResponse(work,fields,info).code()).isEqualTo("RESPONSE_MISMATCH");
        fields.remove("vnp_TmnCode");
        fields.remove("vnp_SecureHash");
        assertThat(gateway.verifiedRefundResponse(work,fields,info).status()).isEqualTo("UNKNOWN");
    }

    @Test void refundResponseWithoutOrderInfoAndLegacyGuardUseIndependentFixture() {
        String ref="0123456789abcdef0123456789abcdef";
        var work=new Work(42,1,"request1",ref,new BigDecimal("190000.00"),"123",
            LocalDateTime.of(2026,11,4,10,0),null,null,null);
        assertThat(gateway.sendRefund(work,work.paymentCreated()).code()).isEqualTo("PAY_REQUEST_UNVERIFIED");
        var fields=new HashMap<>(Map.ofEntries(Map.entry("vnp_ResponseId","r1"),Map.entry("vnp_ResponseCode","00"),
            Map.entry("vnp_Message","OK"),Map.entry("vnp_TmnCode","FIXTURE1"),Map.entry("vnp_TxnRef",ref),
            Map.entry("vnp_Amount","19000000"),Map.entry("vnp_BankCode","NCB"),Map.entry("vnp_PayDate","20261104170000"),
            Map.entry("vnp_TransactionNo","456"),Map.entry("vnp_TransactionType","02"),Map.entry("vnp_TransactionStatus","00")));
        fields.put("vnp_SecureHash","1efef2082d8cd2adf1e2349d1e9085ae9f583053e74e672a86585dbba01c4f77041430db890f7feaad317477a416fba5041a5646e7047268d634750e26d123dd");
        assertThat(gateway.verifiedRefundResponse(work,fields,"Hoan tien Cinema request1").status()).isEqualTo("SUCCEEDED");
        var captured=new Work(42,1,"request1",ref,work.amount(),"123",work.paymentCreated(),null,null,null,"20261031235959","FIXTURE1");
        assertThat(gateway.refundRequest(captured,work.paymentCreated())).containsEntry("vnp_TransactionDate","20261031235959");
        assertThat(gateway.queryRequest(ref,work.paymentCreated(),"20261031235959",work.paymentCreated()))
            .containsEntry("vnp_TransactionDate","20261031235959");
    }

    @Test void acknowledgedRefundCanBeQueriedAfterTimeoutWithoutOrderInfoEcho() throws Exception {
        String ref="0123456789abcdef0123456789abcdef";
        var direct=new Work(42,2,"request2",ref,new BigDecimal("190000.00"),"123",
            LocalDateTime.of(2026,11,4,10,0),null,null,null);
        var pending=refundQuery(ref,"02","05","456","Original payment info");
        pending.put("vnp_Command","refund");
        pending.remove("vnp_OrderInfo");
        pending.put("vnp_SecureHash",sign("abc|refund|00|OK|FIXTURE1|"+ref+"|19000000|NCB|20261104170000|456|02|05|"));
        var result=gateway.verifiedRefundResponse(direct,pending,"Hoan tien Cinema request2");
        assertThat(result.status()).isEqualTo("UNKNOWN");
        assertThat(result.providerReference()).isEqualTo("456");
        var check=new Work(42,2,null,ref,direct.amount(),"123",direct.paymentCreated(),result.providerReference(),"request2",null);
        assertThat(gateway.verifiedRefundQuery(check,refundQuery(ref,"02","00","456","Original payment info")).status()).isEqualTo("SUCCEEDED");
        assertThat(gateway.verifiedRefundQuery(check,refundQuery(ref,"02","09","789","Hoan tien Cinema request2")).status()).isEqualTo("UNKNOWN");
    }

    private static Map<String,String> refundQuery(String ref,String type,String status,String transaction,String info) throws Exception {
        var fields=new HashMap<>(Map.ofEntries(Map.entry("vnp_ResponseId","abc"),Map.entry("vnp_Command","querydr"),
            Map.entry("vnp_ResponseCode","00"),Map.entry("vnp_Message","OK"),Map.entry("vnp_TmnCode","FIXTURE1"),
            Map.entry("vnp_TxnRef",ref),Map.entry("vnp_Amount","19000000"),Map.entry("vnp_BankCode","NCB"),
            Map.entry("vnp_PayDate","20261104170000"),Map.entry("vnp_TransactionNo",transaction),Map.entry("vnp_TransactionType",type),
            Map.entry("vnp_TransactionStatus",status),Map.entry("vnp_OrderInfo",info)));
        fields.put("vnp_SecureHash",sign("abc|querydr|00|OK|FIXTURE1|"+ref+"|19000000|NCB|20261104170000|"
            +transaction+"|"+type+"|"+status+"|"+info+"||"));
        return fields;
    }

    private static String sign(String text) throws Exception {
        var mac=Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec("fixture-query-key".getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }
}
