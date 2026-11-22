package com.ngtoan.cinema.infrastructure.payment;

import com.ngtoan.cinema.application.payment.PaymentStore.Attempt;
import com.ngtoan.cinema.application.payment.PaymentGateway;
import com.ngtoan.cinema.application.payment.RefundStore;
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
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(Vnpay.class);
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("uuuuMMddHHmmss");
    private static final ZoneId VIETNAM=ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String[] QUERY_REQUEST={"RequestId","Version","Command","TmnCode","TxnRef","TransactionDate","CreateDate","IpAddr","OrderInfo"};
    private static final String[] QUERY_RESPONSE={"ResponseId","Command","ResponseCode","Message","TmnCode","TxnRef","Amount",
        "BankCode","PayDate","TransactionNo","TransactionType","TransactionStatus","OrderInfo","PromotionCode","PromotionAmount"};
    private static final String[] REFUND_REQUEST={"RequestId","Version","Command","TmnCode","TransactionType","TxnRef",
        "Amount","TransactionNo","TransactionDate","CreateBy","CreateDate","IpAddr","OrderInfo"};
    private static final String[] REFUND_RESPONSE={"ResponseId","Command","ResponseCode","Message","TmnCode","TxnRef",
        "Amount","BankCode","PayDate","TransactionNo","TransactionType","TransactionStatus","OrderInfo"};
    private final String merchant,secret,returnUrl,queryIp;
    private final URI pay,query;
    private final boolean enabled;
    private final RestClient client;
    @Value("${CINEMA_VNPAY_AUTO_PROCESSING_ENABLED:true}")
    private boolean automaticProcessing=true;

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
    public boolean automaticProcessingEnabled() { return enabled && automaticProcessing; }

    public String link(Attempt attempt,LocalDateTime deadline) {
        var p=new HashMap<String,String>();
        p.put("vnp_Version","2.1.0"); p.put("vnp_Command","pay"); p.put("vnp_TmnCode",merchant);
        p.put("vnp_Amount",amount(attempt.amount())); p.put("vnp_CurrCode","VND"); p.put("vnp_Locale","vn");
        p.put("vnp_TxnRef",attempt.reference()); p.put("vnp_OrderInfo","Thanh toan Cinema "+attempt.booking());
        p.put("vnp_OrderType","other"); p.put("vnp_IpAddr",attempt.ip());
        p.put("vnp_CreateDate",attempt.payDate()!=null?attempt.payDate():date(attempt.created())); p.put("vnp_ExpireDate",date(deadline));
        p.put("vnp_ReturnUrl",returnUrl+"?orderId="+attempt.booking());
        String data=canonical(p);
        return pay+"?"+data+"&vnp_SecureHash="+sign(data);
    }

    public boolean verifiedIpn(Map<String,String> p) {
        return enabled && merchant.equals(p.get("vnp_TmnCode")) && matches(canonical(p),p.get("vnp_SecureHash"));
    }

    public Map<String,String> query(Attempt attempt,LocalDateTime now) {
        if(attempt.payMerchant()!=null && !merchant.equals(attempt.payMerchant())) return Map.of();
        var fields=queryFields(attempt.reference(),attempt.created(),attempt.payDate(),now);
        return verifiedQuery(attempt.reference(),fields)?fields:Map.of();
    }

    private Map<String,String> queryFields(String reference,LocalDateTime created,String originalDate,LocalDateTime now) {
        if(originalDate==null) LOG.warn("vnpay_legacy_payment_date reference={} source=CREATED_AT_INFERRED",reference);
        return post(queryRequest(reference,created,originalDate,now));
    }

    Map<String,String> queryRequest(String reference,LocalDateTime created,LocalDateTime now) {
        return queryRequest(reference,created,null,now);
    }

    Map<String,String> queryRequest(String reference,LocalDateTime created,String originalDate,LocalDateTime now) {
        var p=new HashMap<String,String>();
        p.put("vnp_RequestId",UUID.randomUUID().toString().replace("-","")); p.put("vnp_Version","2.1.0");
        p.put("vnp_Command","querydr"); p.put("vnp_TmnCode",merchant); p.put("vnp_TxnRef",reference);
        p.put("vnp_TransactionDate",originalDate!=null?originalDate:date(created)); p.put("vnp_CreateDate",date(now)); p.put("vnp_IpAddr",queryIp);
        p.put("vnp_OrderInfo","Truy van Cinema "+reference);
        p.put("vnp_SecureHash",sign(join(p,QUERY_REQUEST)));
        return p;
    }

    public RefundStore.Result sendRefund(RefundStore.Work work,LocalDateTime now) {
        if(work.paymentDate()==null) return RefundStore.Result.unknown("PAY_REQUEST_UNVERIFIED");
        if(!merchant.equals(work.paymentMerchant())) return RefundStore.Result.unknown("PAY_MERCHANT_MISMATCH");
        var p=refundRequest(work,now);
        return verifiedRefundResponse(work,post(p),p.get("vnp_OrderInfo"));
    }

    Map<String,String> refundRequest(RefundStore.Work work,LocalDateTime now) {
        var p=new HashMap<String,String>();
        p.put("vnp_RequestId",work.request()); p.put("vnp_Version","2.1.0"); p.put("vnp_Command","refund");
        p.put("vnp_TmnCode",merchant); p.put("vnp_TransactionType","02"); p.put("vnp_TxnRef",work.reference());
        p.put("vnp_Amount",amount(work.amount())); p.put("vnp_TransactionNo",work.originalTransaction());
        p.put("vnp_TransactionDate",work.paymentDate()!=null?work.paymentDate():date(work.paymentCreated())); p.put("vnp_CreateBy","Cinema");
        p.put("vnp_CreateDate",date(now)); p.put("vnp_IpAddr",queryIp);
        p.put("vnp_OrderInfo","Hoan tien Cinema "+work.request());
        p.put("vnp_SecureHash",sign(join(p,REFUND_REQUEST)));
        return p;
    }

    public RefundStore.Result queryRefund(RefundStore.Work work,LocalDateTime now) {
        if(work.paymentMerchant()!=null && !merchant.equals(work.paymentMerchant())) return RefundStore.Result.unknown("PAY_MERCHANT_MISMATCH");
        return verifiedRefundQuery(work,queryFields(work.reference(),work.paymentCreated(),work.paymentDate(),now));
    }

    RefundStore.Result verifiedRefundQuery(RefundStore.Work work,Map<String,String> fields) {
        return refundResult(work,fields,"querydr",QUERY_RESPONSE,null);
    }

    RefundStore.Result verifiedRefundResponse(RefundStore.Work work,Map<String,String> fields,String orderInfo) {
        return refundResult(work,fields,"refund",REFUND_RESPONSE,orderInfo);
    }

    private RefundStore.Result refundResult(RefundStore.Work work,Map<String,String> p,String command,
                                            String[] signature,String orderInfo) {
        if (!enabled || !matches(join(p,signature),p.get("vnp_SecureHash"))) {
            String code=p.getOrDefault("vnp_ResponseCode","");
            return RefundStore.Result.unknown(code.matches("[0-9]{2}") && !"00".equals(code)
                ? "UNVERIFIED_PROVIDER_CODE_"+code : "UNVERIFIED_RESPONSE");
        }
        boolean merchantMatches="refund".equals(command)
            ? optionalMatches(p,"vnp_TmnCode",merchant) : merchant.equals(p.get("vnp_TmnCode"));
        if (!merchantMatches ||
            !work.reference().equals(p.get("vnp_TxnRef")) ||
            !optionalMatches(p,"vnp_Command",command) || !sameAmount(work.amount(),p.get("vnp_Amount")))
            return RefundStore.Result.unknown("RESPONSE_MISMATCH");
        if ("querydr".equals(command) && "01".equals(p.get("vnp_TransactionType")))
            return RefundStore.Result.unknown("ORIGINAL_PAYMENT_ONLY");
        if (!"02".equals(p.get("vnp_TransactionType")))
            return RefundStore.Result.unknown("RESPONSE_MISMATCH");

        String state=p.getOrDefault("vnp_TransactionStatus","");
        String code=p.getOrDefault("vnp_ResponseCode","");
        String provider=p.getOrDefault("vnp_TransactionNo","");
        boolean validReference=provider.matches("[0-9]{1,15}") && !provider.matches("0+")
            && !provider.equals(work.originalTransaction());
        // Direct response belongs to this HTTP call. Query OrderInfo is not a guaranteed
        // echo of our refund request. First full-refund attempt is unambiguous because
        // Refund.PaymentAttemptID is UNIQUE and claim only permits the entire payment.
        // After retries, a query needs an already verified refund provider reference.
        boolean currentAttempt=orderInfo!=null || (validReference && provider.equals(work.providerReference()));
        boolean firstFullRefund=work.number()==1 && work.previousRequest()!=null && validReference;
        if ((currentAttempt || firstFullRefund) && "00".equals(code) && "00".equals(state) && validReference)
            return new RefundStore.Result("SUCCEEDED",code,provider);
        if (currentAttempt && "00".equals(code) && "09".equals(state))
            return new RefundStore.Result("FAILED",state,validReference?provider:null);
        String diagnostic=code.matches("[0-9]{2}") && state.matches("[0-9]{2}")
            ? "00".equals(code)?"REFUND_STATUS_"+state:"PROVIDER_CODE_"+code
            : "RESPONSE_INCOMPLETE";
        return new RefundStore.Result("UNKNOWN",diagnostic,
            "00".equals(code) && currentAttempt && validReference?provider:null);
    }

    private Map<String,String> post(Map<String,String> p) {
        LOG.info("vnpay_request endpoint={} fields={}",query,safeFields(p));
        org.springframework.http.ResponseEntity<Map<String,Object>> entity;
        try {
            entity=client.post().uri(query).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(p)
                .retrieve().toEntity(new ParameterizedTypeReference<Map<String,Object>>() {});
        } catch (org.springframework.web.client.RestClientException error) {
            // Exception messages/bodies may contain credentials or arbitrary provider content.
            LOG.warn("vnpay_transport requestId={} command={} error={} httpStatus={}",p.get("vnp_RequestId"),
                p.get("vnp_Command"),error.getClass().getSimpleName(),
                error instanceof org.springframework.web.client.RestClientResponseException http?http.getStatusCode().value():null);
            throw error;
        }
        var response=entity.getBody();
        var fields=new HashMap<String,String>();
        if (response!=null) response.forEach((key,value)->{if(value instanceof String || value instanceof Number) fields.put(key,value.toString());});
        String[] signature="refund".equals(p.get("vnp_Command"))?REFUND_RESPONSE:QUERY_RESPONSE;
        String signatureState=!fields.containsKey("vnp_SecureHash")?"MISSING":
            matches(join(fields,signature),fields.get("vnp_SecureHash"))?"VALID":"INVALID";
        LOG.info("vnpay_response requestId={} command={} httpStatus={} contentType={} signature={} fields={}",
            p.get("vnp_RequestId"),p.get("vnp_Command"),entity.getStatusCode().value(),entity.getHeaders().getContentType(),
            signatureState,safeFields(fields));
        return fields;
    }

    static Map<String,String> safeFields(Map<String,String> fields) {
        // Strict allowlist: never log signatures, credentials, account/card information or arbitrary bodies.
        var safe=new TreeMap<String,String>();
        for (String name:List.of("RequestId","Version","Command","TmnCode","TxnRef","Amount","TransactionNo",
            "TransactionDate","CreateDate","CreateBy","TransactionType","ResponseId","ResponseCode","TransactionStatus","PayDate",
            "OrderInfo","Message","IpAddr","BankCode","PromotionCode","PromotionAmount")) {
            String value=fields.get("vnp_"+name);
            if (value!=null && value.matches("[A-Za-z0-9 ._-]{0,100}")) safe.put("vnp_"+name,value);
        }
        return safe;
    }

    boolean verifiedQuery(String reference,Map<String,String> fields) {
        return enabled && matches(join(fields,QUERY_RESPONSE),fields.get("vnp_SecureHash")) &&
            merchant.equals(fields.get("vnp_TmnCode")) && reference.equals(fields.get("vnp_TxnRef")) &&
            optionalMatches(fields,"vnp_Command","querydr") && "01".equals(fields.get("vnp_TransactionType")) &&
            "00".equals(fields.get("vnp_ResponseCode"));
    }

    private static boolean sameAmount(BigDecimal expected,String value) {
        return value!=null && value.matches("[0-9]{1,12}") && expected.movePointRight(2).compareTo(new BigDecimal(value))==0;
    }

    private static boolean optionalMatches(Map<String,String> fields,String key,String expected) {
        String value=fields.get(key);
        return value==null || value.isEmpty() || expected.equals(value);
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
