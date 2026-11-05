package com.ngtoan.cinema.application.showtimes;

import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.ShowtimeStatus;
import java.time.LocalDateTime;
import java.util.List;

public interface ShowtimeStore {
    void lockSchedule();

    Showtime find(long id);
    Room room(long id);
    boolean blocksChanges(long id, LocalDateTime now);
    boolean overlaps(long room, Long excluded, LocalDateTime start, LocalDateTime occupiedUntil);
    void save(Showtime showtime);
    List<Showtimes.View> list(LocalDateTime from, LocalDateTime to, LocalDateTime now,
                              Long movie, Long room, ShowtimeStatus status, boolean publicOnly);
    Showtimes.Options options();
}
