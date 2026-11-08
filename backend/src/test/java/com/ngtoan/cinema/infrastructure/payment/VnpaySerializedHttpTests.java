package com.ngtoan.cinema.infrastructure.payment;

import com.ngtoan.cinema.application.payment.RefundStore;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;

/** Real loopback HTTP transport, with the production RestClient serializers/factory.
 * No provider credentials and no external requests. Never print body/checksums on failure. */
class VnpaySerializedHttpTests {
    private static final String FIXTURE_SECRET="boundary-fixture-key";
    private record Received(String method,String contentType,byte[] body) {}

    @Test void refundSerializedBodyHasAnIndependentlyValidSignature() throws Exception { check("refund","12345678"); }
    @Test void querySerializedBodyHasAnIndependentlyValidSignature() throws Exception { check("querydr","12345678"); }
    @Test void optionalEmptyRefundTransactionNumberSignsAnEmptySlot() throws Exception { check("refund",""); }

    private void check(String command,String originalTransaction) throws Exception {
        var received=new ArrayBlockingQueue<Received>(1);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/transaction",exchange->{
            try {
                received.add(new Received(exchange.getRequestMethod(),exchange.getRequestHeaders().getFirst("Content-Type"),
                    exchange.getRequestBody().readAllBytes()));
                byte[] response="{\"vnp_ResponseCode\":\"99\",\"vnp_Message\":\"Unexpected error\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json;charset=utf-8");
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            } finally { exchange.close(); }
        });
        server.start();
        try {
            var gateway=new Vnpay("sandbox","FIXTURE1",FIXTURE_SECRET,
                URI.create("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html"),
                URI.create("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction"),
                "http://localhost:5173/payment/vnpay/return","127.0.0.1");
            var clientField=Vnpay.class.getDeclaredField("client");
            clientField.setAccessible(true);
            var actualClient=(RestClient)clientField.get(gateway);
            var local=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/transaction");
            // Change only the destination in this test, AFTER JSON serialization. Preserve
            // the production JDK transport, timeouts and message converters via mutate().
            clientField.set(gateway,actualClient.mutate().requestInterceptor((request,body,execution)->{
                assertThat(request.getURI().toString()).isEqualTo("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction");
                assertThat(request.getMethod()).isEqualTo(HttpMethod.POST);
                return execution.execute(new HttpRequestWrapper(request) {
                    @Override public URI getURI() { return local; }
                },body);
            }).build());
            String reference="0123456789abcdef0123456789abcdef";
            // Deliberately different from the PAY snapshot: must not reconstruct TransactionDate.
            var created=LocalDateTime.of(2026,11,7,1,2,3);
            var now=LocalDateTime.of(2026,11,8,8,39,9);
            var work=new RefundStore.Work(5,1,"fixture-request-1",reference,new BigDecimal("310000.00"),
                originalTransaction,created,null,null,null,"20261108153757","FIXTURE1");
            var result="refund".equals(command)?gateway.sendRefund(work,now):gateway.queryRefund(work,now);
            assertThat(result.status()).isEqualTo("UNKNOWN");
            assertThat(result.code()).isEqualTo("UNVERIFIED_PROVIDER_CODE_99");
            var capture=received.poll(3,TimeUnit.SECONDS);
            assertThat(capture!=null).as("HTTP request was received locally").isTrue();
            assertThat(capture.method()).isEqualTo("POST");
            assertThat(capture.contentType()).startsWith("application/json");
            // Parse the bytes received by the HTTP server, NOT a pre-serialization map.
            String text=new String(capture.body(),StandardCharsets.UTF_8);
            assertThat(Arrays.equals(capture.body(),text.getBytes(StandardCharsets.UTF_8)))
                .as("body is lossless UTF-8").isTrue();
            var json=JsonMapper.builder().build().readTree(capture.body());
            String[] order="refund".equals(command)
                ? new String[]{"RequestId","Version","Command","TmnCode","TransactionType","TxnRef","Amount",
                    "TransactionNo","TransactionDate","CreateBy","CreateDate","IpAddr","OrderInfo"}
                : new String[]{"RequestId","Version","Command","TmnCode","TxnRef","TransactionDate","CreateDate","IpAddr","OrderInfo"};
            var expectedKeys=new TreeSet<String>();
            var values=new ArrayList<String>();
            for(String field:order) {
                String key="vnp_"+field;
                expectedKeys.add(key);
                assertThat(json.has(key) && json.get(key).isString()).as("JSON string field %s",key).isTrue();
                values.add(json.get(key).asText());
            }
            expectedKeys.add("vnp_SecureHash");
            var actualKeys=new TreeSet<String>();
            json.propertyNames().forEach(actualKeys::add);
            assertThat(actualKeys).isEqualTo(expectedKeys);
            assertThat(json.path("vnp_Command").asText()).isEqualTo(command);
            assertThat(json.path("vnp_Version").asText()).isEqualTo("2.1.0");
            assertThat(json.path("vnp_TmnCode").asText()).isEqualTo("FIXTURE1");
            assertThat(json.path("vnp_TxnRef").asText()).isEqualTo(reference);
            assertThat(json.path("vnp_IpAddr").asText()).isEqualTo("127.0.0.1");
            assertThat(json.path("vnp_TransactionDate").asText()).isEqualTo("20261108153757");
            assertThat(json.path("vnp_CreateDate").asText()).isEqualTo("20261108153909");
            if("refund".equals(command)) {
                assertThat(json.path("vnp_Amount").asText()).isEqualTo("31000000");
                assertThat(json.path("vnp_TransactionType").asText()).isEqualTo("02");
                assertThat(json.path("vnp_TransactionNo").asText()).isEqualTo(originalTransaction);
                assertThat(json.path("vnp_CreateBy").asText()).isEqualTo("Cinema");
            }
            String data=String.join("|",values);
            assertThat(data.contains("%") || data.contains("+")).as("sign plain values, not URL-encoded query").isFalse();
            // Independent JCE calculation on the captured JSON; no call to production
            // sign/join/canonical/request builder and no expected checksum is printed.
            var mac=Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(FIXTURE_SECRET.getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
            byte[] expected=mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            String supplied=json.path("vnp_SecureHash").asText();
            assertThat(supplied.matches("[0-9a-f]{128}")).as("lowercase HMAC-SHA512 hex format").isTrue();
            boolean matches=MessageDigest.isEqual(expected,HexFormat.of().parseHex(supplied));
            assertThat(matches).as("HMAC matches actual serialized HTTP body for %s",command).isTrue();
            System.out.println("vnpay_boundary_fixture command="+command+" optionalEmpty="+originalTransaction.isEmpty()
                +" fields=MATCH jsonTypes=MATCH utf8=MATCH dates=MATCH signature=MATCH transport=LOOPBACK_HTTP");
        } finally { server.stop(0); }
    }
}
