package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.showtimes.Showtimes;
import com.ngtoan.cinema.domain.enums.ShowtimeStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
public class ShowtimesController {
    private final Showtimes showtimes;

    public ShowtimesController(Showtimes showtimes) { this.showtimes = showtimes; }

    @GetMapping("/api/showtimes")
    ResponseEntity<List<Showtimes.View>> publicList(@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate date, @RequestParam(required=false) Long movieId) {
        return response(showtimes.list(date, movieId, null, null, true));
    }

    @GetMapping("/api/admin/showtimes")
    ResponseEntity<List<Showtimes.View>> list(@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate date, @RequestParam(required=false) Long movieId,
            @RequestParam(required=false) Long roomId, @RequestParam(required=false) ShowtimeStatus status) {
        return response(showtimes.list(date, movieId, roomId, status, false));
    }

    @GetMapping("/api/admin/showtimes/options")
    ResponseEntity<Showtimes.Options> options() { return response(showtimes.options()); }

    @PostMapping("/api/admin/showtimes")
    ResponseEntity<Void> create(@RequestBody Showtimes.Input input) {
        showtimes.save(null, input);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PatchMapping("/api/admin/showtimes/{id}")
    ResponseEntity<Void> update(@PathVariable long id, @RequestBody Showtimes.Input input) {
        showtimes.save(id, input);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/admin/showtimes/{id}/open")
    ResponseEntity<Void> open(@PathVariable long id, @RequestBody Showtimes.Action action) {
        showtimes.open(id, action);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/admin/showtimes/{id}/cancel")
    ResponseEntity<Void> cancel(@PathVariable long id, @RequestBody Showtimes.Action action) {
        showtimes.cancel(id, action);
        return ResponseEntity.noContent().build();
    }

    private static <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
