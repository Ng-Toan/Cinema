package com.ngtoan.cinema;

import com.ngtoan.cinema.application.rooms.Rooms;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.showtimes.Showtimes;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoomsIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired Rooms rooms;
    @Autowired Showtimes showtimes;
    @Autowired JdbcTemplate jdbc;

    @Test void layoutCapacityAndCoupleMaintenance() {
        var layouts = rooms.list();
        assertThat(layouts).hasSize(7);
        var positions = layouts.stream().flatMap(layout -> layout.seats().stream()).toList();
        assertThat(positions).hasSize(947);
        assertThat(positions.stream().filter(seat -> seat.secondId() != null).count()).isEqualTo(53);
        assertThat(positions.stream().filter(seat -> seat.type().equals("VIP")).count()).isEqualTo(252);
        assertThat(positions.stream().filter(seat -> seat.type().equals("Thường")).count()).isEqualTo(642);
        for (var layout : layouts) {
            int capacity = capacity(layout, false);
            assertThat(capacity).isIn(200, 144, 84);
            int[] aisles = capacity == 200 ? new int[]{4, 16} : capacity == 144 ? new int[]{3, 13} : new int[]{6};
            for (var seat : layout.seats()) {
                if (seat.secondId() != null) assertThat(aisles).doesNotContain(seat.number());
            }
        }
        assertThat(layouts.stream().mapToInt(layout -> capacity(layout, false)).sum()).isEqualTo(1000);
        var medium = layouts.get(2);
        assertThat(medium.seats()).filteredOn(seat -> seat.code().equals("I01") || seat.code().equals("I16"))
            .extracting(Rooms.Position::type).containsExactly("Thường", "Thường");
        var couple = medium.seats().stream().filter(seat -> seat.code().equals("I02")).findFirst().orElseThrow();
        assertThat(couple.secondCode()).isEqualTo("I03");
        long roomId = Long.parseLong(medium.room().id());
        long seatId = Long.parseLong(couple.id());
        try {
            rooms.changeSeat(roomId, seatId, couple.active(), false);
            assertThat(rooms.detail(roomId).seats()).filteredOn(seat -> seat.id().equals(couple.id()))
                .singleElement().satisfies(seat -> {
                    assertThat(seat.active()).isFalse();
                    assertThat(seat.secondId()).isEqualTo(couple.secondId());
                });
            assertThat(capacity(rooms.detail(roomId), true))
                .isEqualTo(capacity(medium, true) - (couple.active() ? 2 : 0));
            assertThat(rooms.detail(Long.parseLong(layouts.get(3).room().id()))).isEqualTo(layouts.get(3));
        } finally {
            rooms.changeSeat(roomId, seatId, false, couple.active());
        }
        var single = medium.seats().stream().filter(seat -> seat.code().equals("I01")).findFirst().orElseThrow();
        long singleId = Long.parseLong(single.id());
        try {
            rooms.changeSeat(roomId, singleId, single.active(), false);
            assertThat(capacity(rooms.detail(roomId), true))
                .isEqualTo(capacity(medium, true) - (single.active() ? 1 : 0));
        } finally {
            rooms.changeSeat(roomId, singleId, false, single.active());
        }
    }

    private static int capacity(Rooms.Layout layout, boolean availableOnly) {
        return layout.seats().stream().filter(seat -> !availableOnly || seat.active())
            .mapToInt(seat -> seat.secondId() == null ? 1 : 2).sum();
    }

    @Test void closingAndSchedulingCannotBothSucceed() throws Exception {
        var room = rooms.list().getLast().room();
        long roomId = Long.parseLong(room.id());
        String title = "room-race-" + UUID.randomUUID();
        var date = LocalDate.now(Showtimes.VIETNAM).plusDays(3);
        jdbc.update("INSERT dbo.Movie(Title,DurationMinutes,AgeRating,Status,ReleaseDate) VALUES(?,90,'P','PUBLISHED',?)", title, date);
        long movieId = jdbc.queryForObject("SELECT MovieID FROM dbo.Movie WHERE Title=?", Long.class, title);
        var input = new Showtimes.Input(movieId, roomId, date.atTime(18, 0), null);
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            if (!room.active()) rooms.changeRoom(roomId, false, true);
            var close = pool.submit(() -> {
                gate.await();
                try { rooms.changeRoom(roomId, true, false); return true; }
                catch (Movies.Failure failure) { assertThat(failure.code).isEqualTo("room_in_use"); return false; }
            });
            var create = pool.submit(() -> {
                gate.await();
                try { showtimes.save(null, input); return true; }
                catch (Movies.Failure failure) { assertThat(failure.getMessage()).contains("phòng đang hoạt động"); return false; }
            });
            gate.countDown();
            boolean closed = close.get(20, TimeUnit.SECONDS);
            assertThat(create.get(20, TimeUnit.SECONDS)).isNotEqualTo(closed);
            if (closed) {
                assertThatThrownBy(() -> showtimes.save(null, input)).isInstanceOf(Movies.Failure.class);
                rooms.changeRoom(roomId, false, true);
                showtimes.save(null, input);
            }
            assertThatThrownBy(() -> rooms.changeRoom(roomId, true, false))
                .isInstanceOf(Movies.Failure.class).hasMessageContaining("Mã suất");
            var draft = showtimes.list(date, movieId, roomId, null, false).getFirst();
            showtimes.open(Long.parseLong(draft.id()), new Showtimes.Action(draft.version(), null));
            assertThat(showtimes.list(date, movieId, roomId, null, true)).hasSize(1);
            var opened = showtimes.list(date, movieId, roomId, null, false).getFirst();
            showtimes.cancel(Long.parseLong(opened.id()), new Showtimes.Action(opened.version(), "Dọn dữ liệu kiểm thử"));
            rooms.changeRoom(roomId, true, false);
            assertThatThrownBy(() -> showtimes.save(null, input)).isInstanceOf(Movies.Failure.class)
                .hasMessageContaining("phòng đang hoạt động");
        } finally {
            jdbc.update("DELETE dbo.ShowtimePrice WHERE ShowtimeID IN (SELECT ShowtimeID FROM dbo.Showtime WHERE MovieID=?)", movieId);jdbc.update("DELETE dbo.ShowtimeSeat WHERE ShowtimeID IN (SELECT ShowtimeID FROM dbo.Showtime WHERE MovieID=?)", movieId);jdbc.update("DELETE dbo.Showtime WHERE MovieID=?", movieId);
            jdbc.update("DELETE dbo.Movie WHERE MovieID=?", movieId);
            var current = rooms.detail(roomId).room();
            if (current.active() != room.active()) rooms.changeRoom(roomId, current.active(), room.active());
        }
    }
}
