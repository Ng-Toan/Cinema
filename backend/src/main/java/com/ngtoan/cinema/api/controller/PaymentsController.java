package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.payment.Payments;
import com.ngtoan.cinema.application.payment.Orders;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
public class PaymentsController {
    private final Payments payments;
    private final Orders orders;
    public PaymentsController(Payments payments,Orders orders) { this.payments=payments;this.orders=orders; }

    @PostMapping("/api/payments/vnpay/{booking}")
    ResponseEntity<Payments.Checkout> checkout(@AuthenticationPrincipal Jwt jwt,@PathVariable long booking,
        @RequestBody Payments.Request request,HttpServletRequest servlet) {
        return privateResponse(payments.start(owner(jwt),booking,request,servlet.getRemoteAddr()));
    }

    @GetMapping("/api/payments/vnpay/ipn")
    Map<String,String> ipn(@RequestParam MultiValueMap<String,String> params) {
        var fields=new HashMap<String,String>();
        String code="97";
        if (params.entrySet().stream().allMatch(e->e.getValue().size()==1)) {
            params.forEach((key,value)->fields.put(key,value.getFirst()));
            try { code=payments.ipn(fields); }
            catch (RuntimeException ignored) { code="99"; }
        }
        return Map.of("RspCode",code,"Message",switch(code) {
            case "00" -> "Confirm Success";
            case "01" -> "Order not found";
            case "02" -> "Order already confirmed";
            case "04" -> "Invalid amount";
            case "97" -> "Invalid signature";
            default -> "Unknown error";
        });
    }

    @GetMapping("/api/orders")
    ResponseEntity<?> orders(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="ALL") String tab,
        @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="8") int size) {
        return privateResponse(orders.page(owner(jwt),tab,page,size));
    }

    @PostMapping("/api/orders/{booking}/cancel")
    ResponseEntity<?> cancel(@AuthenticationPrincipal Jwt jwt,@PathVariable long booking) {
        return privateResponse(payments.cancel(owner(jwt),booking));
    }

    @GetMapping("/api/orders/{booking}")
    ResponseEntity<Payments.View> order(@AuthenticationPrincipal Jwt jwt,@PathVariable long booking) {
        return privateResponse(payments.view(owner(jwt),booking));
    }
    private static long owner(Jwt jwt) { return Long.parseLong(jwt.getSubject()); }
    private static <T> ResponseEntity<T> privateResponse(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
