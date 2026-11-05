package com.ngtoan.cinema.infrastructure.payment;

import com.ngtoan.cinema.application.payment.PaymentStore.Attempt;
import com.ngtoan.cinema.application.payment.PaymentGateway;
import java.math.BigDecimal;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.core.ParameterizedTypeReference;

@Component
public class Vnpay implements PaymentGateway {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("uuuuMMddHHmmss");
    private static final ZoneId VIETNAM=ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String[] QUERY_REQUEST={"RequestId","Version","Command","TmnCode","TxnRef","TransactionDate","CreateDate","IpAddr","OrderInfo"};
    private static final String[] QUERY_RESPONSE={"ResponseId","Command","ResponseCode","Message","TmnCode","TxnRef","Amount",
        "BankCode","PayDate","TransactionNo","TransactionType","TransactionStatus","OrderInfo","PromotionCode","PromotionAmount"};
    private final String merchant,secret,returnUrl,queryIp;
    private final URI pay,query;
    private final boolean enabled;
    private final RestClient client;

    public Vnpay(@Value("${CINEMA_VNPAY_MODE:off}") String mode,
                 @Value("${CINEMA_VNPAY_TMN_CODE:}") String merchant,
                 @Value("${CINEMA_VNPAY_HASH_SECRET:}") String secret,
                 @Value("${CINEMA_VNPAY_PAY_URL:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}") URI pay,
                 @Value("${CINEMA_VNPAY_QUERY_URL:https://sandbox.vnpayment.vn/merchant_webapi/api/transaction}") URI query,
                 @Value("${CINEMA_VNPAY_RETURN_URL:http://localhost:5173/payment/vnpay/return}") String returnUrl,
                 @Value("${CINEMA_VNPAY_QUERY_IP:127.0.0.1}") String queryIp) {
        if (!Set.of("off","sandbox").contains(mode)) throw new IllegalArgumentException("Only VNPAY Sandbox is supported");
        this.enabled="sandbox".equals(mode);
        this.merchant=merchant; this.secret=secret; this.pay=pay; this.query=query; this.returnUrl=returnUrl; this.queryIp=queryIp;
        if (enabled && (!merchant.matches("[A-Za-z0-9]{8}") || secret.isBlank() || !sandbox(pay) || !sandbox(query) ||
            !validReturn(URI.create(returnUrl)) || !queryIp.matches("[0-9a-fA-F:.]{2,45}")))
            throw new IllegalArgumentException("Invalid VNPAY Sandbox configuration");
        var transport=new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build());
        transport.setReadTimeout(Duration.ofSeconds(6));
        client=RestClient.builder().requestFactory(transport).build();
    }

    public boolean enabled() { return enabled; }

    public String link(Attempt attempt,LocalDateTime deadline) {
        var p=new HashMap<String,String>();
        p.put("vnp_Version","2.1.0"); p.put("vnp_Command","pay"); p.put("vnp_TmnCode",merchant);
        p.put("vnp_Amount",amount(attempt.amount())); p.put("vnp_CurrCode","VND"); p.put("vnp_Locale","vn");
        p.put("vnp_TxnRef",attempt.reference()); p.put("vnp_OrderInfo","Thanh toan Cinema "+attempt.booking());
        p.put("vnp_OrderType","other"); p.put("vnp_IpAddr",attempt.ip());
        p.put("vnp_CreateDate",date(attempt.created())); p.put("vnp_ExpireDate",date(deadline));
        p.put("vnp_ReturnUrl",returnUrl+"?orderId="+attempt.booking());
        String data=canonical(p);
        return pay+"?"+data+"&vnp_SecureHash="+sign(data);
    }

    public boolean verifiedIpn(Map<String,String> p) {
        return enabled && merchant.equals(p.get("vnp_TmnCode")) && matches(canonical(p),p.get("vnp_SecureHash"));
    }

    public Map<String,String> query(Attempt attempt,LocalDateTime now) {
        var p=new HashMap<String,String>();
        p.put("vnp_RequestId",UUID.randomUUID().toString().replace("-","")); p.put("vnp_Version","2.1.0");
        p.put("vnp_Command","querydr"); p.put("vnp_TmnCode",merchant); p.put("vnp_TxnRef",attempt.reference());
        p.put("vnp_TransactionDate",date(attempt.created())); p.put("vnp_CreateDate",date(now)); p.put("vnp_IpAddr",queryIp);
        p.put("vnp_OrderInfo","Truy van Cinema "+attempt.booking());
        p.put("vnp_SecureHash",sign(join(p,QUERY_REQUEST)));
        var response=client.post().uri(query).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(p)
            .retrieve().body(new ParameterizedTypeReference<Map<String,Object>>() {});
        if (response==null) return Map.of();
        var fields=new HashMap<String,String>();
        response.forEach((key,value)->{if(value instanceof String || value instanceof Number) fields.put(key,value.toString());});
        return verifiedQuery(attempt.reference(),fields)?fields:Map.of();
    }

    boolean verifiedQuery(String reference,Map<String,String> fields) {
        return enabled && matches(join(fields,QUERY_RESPONSE),fields.get("vnp_SecureHash")) &&
            merchant.equals(fields.get("vnp_TmnCode")) && reference.equals(fields.get("vnp_TxnRef")) &&
            "querydr".equals(fields.get("vnp_Command")) && "01".equals(fields.get("vnp_TransactionType")) &&
            "00".equals(fields.get("vnp_ResponseCode"));
    }

    public static String amount(BigDecimal amount) { return amount.movePointRight(2).toBigIntegerExact().toString(); }

    private static String canonical(Map<String,String> p) {
        return new TreeMap<>(p).entrySet().stream().filter(e->e.getKey().startsWith("vnp_") &&
            !Set.of("vnp_SecureHash","vnp_SecureHashType").contains(e.getKey()) && !e.getValue().isEmpty())
            .map(e->encode(e.getKey())+"="+encode(e.getValue())).collect(Collectors.joining("&"));
    }
    private static String encode(String value) { return URLEncoder.encode(value,StandardCharsets.US_ASCII); }
    private static String date(LocalDateTime value) { return value.atOffset(ZoneOffset.UTC).atZoneSameInstant(VIETNAM).format(DATE); }
    private static String join(Map<String,String> p,String[] fields) {
        return Arrays.stream(fields).map(k->p.getOrDefault("vnp_"+k,"")).collect(Collectors.joining("|"));
    }
    private String sign(String value) {
        try {
            var mac=Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException error) { throw new IllegalStateException("VNPAY signature unavailable",error); }
    }
    private boolean matches(String data,String supplied) {
        return supplied!=null && supplied.matches("[0-9a-fA-F]{128}") &&
            MessageDigest.isEqual(sign(data).getBytes(StandardCharsets.US_ASCII),supplied.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }
    private static boolean sandbox(URI uri) {
        return "https".equals(uri.getScheme()) && "sandbox.vnpayment.vn".equals(uri.getHost()) &&
            uri.getUserInfo()==null && uri.getPort()==-1 && uri.getRawQuery()==null && uri.getFragment()==null;
    }
    private static boolean validReturn(URI uri) {
        return uri.getHost()!=null && uri.getRawQuery()==null && uri.getFragment()==null && uri.getUserInfo()==null &&
            ("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) && Set.of("localhost","127.0.0.1").contains(uri.getHost())));
    }
}
