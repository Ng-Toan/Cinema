package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.payment.Refunds;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/refunds")
public class AdminRefundsController {
    private final Refunds refunds;
    public AdminRefundsController(Refunds refunds) { this.refunds=refunds; }

    @GetMapping
    ResponseEntity<?> list(@RequestParam(required=false) Long booking,@RequestParam(required=false) Long account,@RequestParam(required=false) Long before) {
        return response(refunds.list(booking,account,before));
    }

    @GetMapping("/{id}")
    ResponseEntity<?> detail(@PathVariable long id) { return response(refunds.detail(id)); }

    @PostMapping("/{id}/reconcile")
    ResponseEntity<?> reconcile(@PathVariable long id) { return response(refunds.act(id,"reconcile")); }

    @PostMapping("/{id}/retry")
    ResponseEntity<?> retry(@PathVariable long id) { return response(refunds.act(id,"retry")); }

    @PostMapping("/{id}/confirm")
    ResponseEntity<?> confirm(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return response(refunds.confirmManually(id,Long.parseLong(jwt.getSubject())));
    }

    private static ResponseEntity<?> response(Object body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
