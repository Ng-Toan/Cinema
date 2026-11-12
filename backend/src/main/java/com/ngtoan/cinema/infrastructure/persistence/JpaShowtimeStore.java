package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.showtimes.*;
import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
public class JpaShowtimeStore implements ShowtimeStore {
    @org.springframework.beans.factory.annotation.Autowired private java.time.Clock reportingClock;
    private static final String BLOCKING_BOOKINGS = """
        (
            EXISTS (SELECT 1 FROM dbo.Booking b WHERE b.ShowtimeID=s.ShowtimeID AND
                (b.Status='CONFIRMED' OR (b.Status='PENDING_PAYMENT' AND b.HoldExpiresAt>:at)
                 OR EXISTS (SELECT 1 FROM dbo.PaymentAttempt p WHERE p.BookingID=b.BookingID
                     AND p.Status IN ('PENDING','UNKNOWN','SUCCEEDED'))))
            OR EXISTS (SELECT 1 FROM dbo.ShowtimeSeat ss WHERE ss.ShowtimeID=s.ShowtimeID AND ss.Status='SOLD')
            OR EXISTS (SELECT 1 FROM dbo.BookingSeat bs JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID
                WHERE bs.ShowtimeID=s.ShowtimeID AND t.Status='VALID')
        )
        """;
    @PersistenceContext private EntityManager em;
    private final com.ngtoan.cinema.application.booking.SeatHoldStore inventory;

    public JpaShowtimeStore(com.ngtoan.cinema.application.booking.SeatHoldStore inventory) {
        this.inventory = inventory;
    }

    public void lockSchedule() {
        // Every schedule mutation locks the same first room key (or the empty range).
        // SQL Server holds the update/range lock until the application transaction ends.
        em.createNativeQuery("""
            SELECT TOP (1) RoomID FROM dbo.Room WITH (UPDLOCK, HOLDLOCK)
            ORDER BY RoomID
            """).getResultList();
    }

    public Showtime find(long id) { return em.find(Showtime.class, id, LockModeType.PESSIMISTIC_WRITE); }
    public Room room(long id) { return em.find(Room.class, id, LockModeType.PESSIMISTIC_WRITE); }

    public boolean blocksChanges(long id, LocalDateTime now) {
        return !em.createNativeQuery("SELECT s.ShowtimeID FROM dbo.Showtime s WHERE s.ShowtimeID=:id AND " + BLOCKING_BOOKINGS, Long.class)
            .setParameter("id", id).setParameter("at", now).getResultList().isEmpty();
    }

    public boolean overlaps(long room, Long excluded, LocalDateTime start, LocalDateTime occupiedUntil) {
        return ((Number) em.createNativeQuery("""
            SELECT COUNT_BIG(*) FROM dbo.Showtime
            WHERE RoomID=:room AND ShowtimeID<>:excluded AND Status<>'CANCELLED'
              AND StartAt<:occupiedUntil AND EndAt>:freeBy
            """).setParameter("room", room).setParameter("excluded", excluded == null ? 0L : excluded)
            .setParameter("freeBy", start.minusMinutes(Showtimes.CLEANUP))
            .setParameter("occupiedUntil", occupiedUntil).getSingleResult()).longValue() > 0;
    }

    public void save(Showtime showtime) {
        if (showtime.getShowtimeId() == null) em.persist(showtime);
        em.flush();
        inventory.prices(showtime.getShowtimeId(), null);
        inventory.inventory(showtime.getShowtimeId());
        if(showtime.getStatus()==ShowtimeStatus.OPEN && showtime.getStartAt().isAfter(LocalDateTime.ofInstant(reportingClock.instant(),java.time.ZoneOffset.UTC))) {
            int capacity=inventory.seats(showtime.getShowtimeId()).stream().filter(seat->!"BLOCKED".equals(seat.status())).mapToInt(seat->seat.second()==null?1:2).sum();
            em.createNativeQuery("UPDATE dbo.Showtime SET SalesCapacitySnapshot=:capacity,CapacityCapturedAt=:capturedAt,CapacityRoomID=RoomID,CapacityGeneration=CapacityGeneration+1 WHERE ShowtimeID=:id")
                .setParameter("capacity",capacity).setParameter("capturedAt",LocalDateTime.ofInstant(reportingClock.instant(),java.time.ZoneOffset.UTC)).setParameter("id",showtime.getShowtimeId()).executeUpdate();
        }
    }

    public List<Showtimes.View> list(LocalDateTime from, LocalDateTime to, LocalDateTime now,
                                    Long movie, Long room, ShowtimeStatus status, boolean publicOnly) {
        var query = em.createQuery("""
            select s,m.title,r.name
            from Showtime s, Movie m, Room r
            where s.movieId=m.movieId and s.roomId=r.roomId and s.startAt>=:from and s.startAt<:to
            """ + (movie == null ? "" : " and s.movieId=:movie")
                + (room == null ? "" : " and s.roomId=:room")
                + (status == null ? "" : " and s.status=:status")
                + (publicOnly ? " and s.startAt>:now"
                    + " and s.status=com.ngtoan.cinema.domain.enums.ShowtimeStatus.OPEN"
                    + " and m.status=com.ngtoan.cinema.domain.enums.MovieStatus.PUBLISHED"
                    + " and r.status=com.ngtoan.cinema.domain.enums.RoomStatus.ACTIVE" : "")
                + " order by s.startAt,s.showtimeId", Object[].class)
            .setParameter("from", from).setParameter("to", to);
        if (movie != null) query.setParameter("movie", movie);
        if (room != null) query.setParameter("room", room);
        if (status != null) query.setParameter("status", status);
        if (publicOnly) query.setParameter("now", now);
        List<?> blockedIds = publicOnly ? List.of() : em.createNativeQuery("""
            SELECT s.ShowtimeID FROM dbo.Showtime s WHERE s.StartAt>=:from AND s.StartAt<:to AND
            """ + BLOCKING_BOOKINGS, Long.class).setParameter("from", from).setParameter("to", to)
            .setParameter("at", now).getResultList();
        Set<Long> blocked = blockedIds.stream().map(Long.class::cast).collect(Collectors.toSet());
        return query.getResultList().stream().map(row -> {
            Showtime s = (Showtime) row[0];
            boolean future = s.getStartAt().isAfter(now);
            boolean draft = s.getStatus() == ShowtimeStatus.DRAFT;
            return new Showtimes.View(s.getShowtimeId().toString(), s.getMovieId().toString(), (String) row[1],
                s.getRoomId().toString(), (String) row[2], s.getStartAt().toInstant(ZoneOffset.UTC),
                s.getEndAt().toInstant(ZoneOffset.UTC), s.getEndAt().plusMinutes(future ? Showtimes.CLEANUP : s.getCleanupMinutes()).toInstant(ZoneOffset.UTC),
                s.getStatus(), publicOnly ? null : s.getVersion().toString(), publicOnly ? null : s.getCancellationReason(),
                !publicOnly && future && (draft || s.getStatus() == ShowtimeStatus.OPEN) && !blocked.contains(s.getShowtimeId()),
                !publicOnly && future && draft);
        }).toList();
    }

    public Showtimes.Options options() {
        var movies = em.createQuery("from Movie m where m.status=:published and m.releaseDate is not null and m.durationMinutes>0 order by m.title", Movie.class)
            .setParameter("published", MovieStatus.PUBLISHED).getResultList().stream()
            .map(m -> new Showtimes.MovieOption(m.getMovieId().toString(), m.getTitle(), m.getDurationMinutes())).toList();
        var rooms = em.createQuery("from Room r order by r.name", Room.class).getResultList().stream()
            .map(r -> new Showtimes.RoomOption(r.getRoomId().toString(), r.getName(), r.getStatus() == RoomStatus.ACTIVE)).toList();
        return new Showtimes.Options(movies, rooms);
    }
}
