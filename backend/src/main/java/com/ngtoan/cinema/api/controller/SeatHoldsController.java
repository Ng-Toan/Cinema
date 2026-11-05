package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.booking.SeatHolds;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/seat-holds")
public class SeatHoldsController {
    private final SeatHolds holds;
    public SeatHoldsController(SeatHolds holds) { this.holds = holds; }

    @GetMapping("/showtimes/{show}")
    ResponseEntity<SeatHolds.Snapshot> snapshot(@AuthenticationPrincipal Jwt jwt, @PathVariable long show) {
        return response(holds.snapshot(account(jwt), show));
    }

    @PostMapping("/showtimes/{show}")
    ResponseEntity<SeatHolds.Order> create(@AuthenticationPrincipal Jwt jwt, @PathVariable long show,
            @RequestHeader("Idempotency-Key") UUID key, @RequestBody SeatHolds.Request request) {
        if (request.showVersion() == null)
            throw new com.ngtoan.cinema.application.movies.Movies.Failure(400, "showtime_version_required", "Vui lòng tải lại thông tin suất.");
        return response(holds.save(account(jwt), show, null, key, request));
    }

    @GetMapping("/{booking}")
    ResponseEntity<SeatHolds.Order> read(@AuthenticationPrincipal Jwt jwt, @PathVariable long booking) {
        return response(holds.detail(account(jwt), booking));
    }

    @PatchMapping("/{booking}")
    ResponseEntity<SeatHolds.Order> change(@AuthenticationPrincipal Jwt jwt, @PathVariable long booking,
            @RequestHeader("Idempotency-Key") UUID key, @RequestBody SeatHolds.Request request) {
        return response(holds.change(account(jwt), booking, key, request));
    }

    @PostMapping("/{booking}/release")
    ResponseEntity<SeatHolds.Order> release(@AuthenticationPrincipal Jwt jwt, @PathVariable long booking,
            @RequestHeader("Idempotency-Key") UUID key, @RequestBody SeatHolds.Request request) {
        return response(holds.release(account(jwt), booking, key, request.generation()));
    }

    private static long account(Jwt jwt) { return Long.parseLong(jwt.getSubject()); }
    private static <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
