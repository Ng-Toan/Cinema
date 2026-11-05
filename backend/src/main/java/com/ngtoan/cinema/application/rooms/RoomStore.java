package com.ngtoan.cinema.application.rooms;

import java.time.LocalDateTime;
import java.util.List;

public interface RoomStore {
    List<Rooms.RoomView> list();
    List<Rooms.Position> positions(long room);
    List<String> blockingShows(long room, LocalDateTime now);
    boolean hasReservations(long first, Long second, LocalDateTime now);
    void changeRoom(long room, boolean active);
    List<Long> publicShows(long room, LocalDateTime now);
    void changeSeats(long first, Long second, boolean active);
}
