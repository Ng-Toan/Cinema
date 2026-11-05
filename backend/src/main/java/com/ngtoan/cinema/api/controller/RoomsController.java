package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.rooms.Rooms;
import com.ngtoan.cinema.application.movies.Movies;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/admin/rooms")
public class RoomsController {
    private final Rooms rooms;
    public RoomsController(Rooms rooms) { this.rooms = rooms; }
    record State(Boolean expected, Boolean active) {
        void validate() {
            if (expected == null || active == null)
                throw new Movies.Failure(400, "invalid_room_state", "Thiếu trạng thái phòng hoặc ghế.");
        }
    }
    record SeatKind(String name, int capacity) {}

    @GetMapping ResponseEntity<List<Rooms.Layout>> list() { return response(rooms.list()); }
    @GetMapping("/{room}") ResponseEntity<Rooms.Layout> detail(@PathVariable long room) { return response(rooms.detail(room)); }
    @GetMapping("/seat-types") ResponseEntity<List<SeatKind>> types() {
        return response(List.of(new SeatKind("Thường", 1), new SeatKind("VIP", 1), new SeatKind("Couple", 2)));
    }
    @PatchMapping("/{room}") ResponseEntity<Void> room(@PathVariable long room, @RequestBody State state) {
        state.validate();
        rooms.changeRoom(room, state.expected(), state.active());
        return ResponseEntity.noContent().build();
    }
    @PatchMapping("/{room}/seats/{seat}") ResponseEntity<Void> seat(@PathVariable long room, @PathVariable long seat, @RequestBody State state) {
        state.validate();
        rooms.changeSeat(room, seat, state.expected(), state.active());
        return ResponseEntity.noContent().build();
    }
    private static <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
