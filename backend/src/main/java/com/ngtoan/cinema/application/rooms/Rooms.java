package com.ngtoan.cinema.application.rooms;

import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class Rooms {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;

    public record RoomView(String id, String name, boolean active) {}
    public record Position(String id, String secondId, String row, int number, String code, String secondCode,
                           String type, boolean active) {}
    public record Layout(RoomView room, List<Position> seats) {}
    private final RoomStore store;
    private final ShowtimeStore schedule;
    private final Clock clock;

    private final org.springframework.context.ApplicationEventPublisher events;

    public Rooms(RoomStore store, ShowtimeStore schedule, Clock clock, org.springframework.context.ApplicationEventPublisher events) {
        this.store = store;
        this.schedule = schedule;
        this.clock = clock;
        this.events = events;
    }

    public List<Layout> list() {
        return store.list().stream().map(room -> new Layout(room, store.positions(Long.parseLong(room.id())))).toList();
    }

    public Layout detail(long id) {
        return new Layout(requireRoom(id), store.positions(id));
    }

    private RoomView requireRoom(long id) {
        return store.list().stream().filter(room -> room.id().equals(Long.toString(id))).findFirst()
            .orElseThrow(() -> new Movies.Failure(404, "room_not_found", "Không tìm thấy phòng."));
    }

    @Transactional
    public void changeRoom(long id, boolean expected, boolean active) {
        schedule.lockSchedule();
        var room = requireRoom(id);
        checkState(expected, room.active());
        if (!active) {
            var blocked = store.blockingShows(id, now());
            if (!blocked.isEmpty()) throw new Movies.Failure(409, "room_in_use",
                "Phòng còn suất chưa kết thúc. Mã suất: " + String.join(", ", blocked));
        }
        var before=audits.snapshot("Room",id);store.changeRoom(id, active);audits.changed(audits.requester(),"ROOM_STATUS_CHANGED","Room",id,before);
    }

    @Transactional
    public void changeSeat(long room, long id, boolean expected, boolean active) {
        schedule.lockSchedule();
        requireRoom(room);
        var seat = store.positions(room).stream().filter(p -> p.id().equals(Long.toString(id))).findFirst()
            .orElseThrow(() -> new Movies.Failure(404, "seat_not_found", "Không tìm thấy ô ghế."));
        checkState(expected, seat.active());
        Long second = seat.secondId() == null ? null : Long.valueOf(seat.secondId());
        if (!active && store.hasReservations(id, second, now()))
            throw new Movies.Failure(409, "seat_in_use", "Ghế đang có lượt giữ hoặc vé còn hiệu lực.");
        var before=audits.snapshot("Seat",id);store.changeSeats(id, second, active);audits.changed(audits.requester(),"SEAT_STATUS_CHANGED","Seat",id,before);
        store.publicShows(room, now()).forEach(show -> events.publishEvent(new com.ngtoan.cinema.application.booking.SeatHolds.Changed(show)));
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static void checkState(boolean expected, boolean current) {
        if (expected != current) throw new Movies.Failure(409, "room_changed", "Dữ liệu đã thay đổi. Vui lòng tải lại.");
    }
}
