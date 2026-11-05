package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.booking.SeatHoldStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcSeatHoldStore implements SeatHoldStore {
    private static final String HOLD = """
        SELECT BookingID,AccountID,ShowtimeID,HoldExpiresAt,HoldGeneration,Status,TotalAmount FROM dbo.Booking
        """;
    private static final RowMapper<Hold> READ_HOLD = (rs, index) -> new Hold(rs.getLong(1), rs.getLong(2),
        rs.getLong(3), rs.getObject(4, LocalDateTime.class), rs.getInt(5), rs.getString(6), rs.getBigDecimal(7));
    private final JdbcTemplate jdbc;

    public JdbcSeatHoldStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Show show(long id) {
        return jdbc.query("""
            SELECT s.ShowtimeID,m.Title,r.Name,s.StartAt,
              CASE WHEN s.Status='OPEN' AND m.Status='PUBLISHED' AND r.Status='ACTIVE' THEN 1 ELSE 0 END,s.Version
            FROM dbo.Showtime s JOIN dbo.Movie m ON m.MovieID=s.MovieID JOIN dbo.Room r ON r.RoomID=s.RoomID
            WHERE s.ShowtimeID=?
            """, (rs, i) -> new Show(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getObject(4, LocalDateTime.class), rs.getBoolean(5), rs.getString(6)), id).stream().findFirst().orElse(null);
    }

    public void prices(Long show, LocalDateTime futureFrom) {
        jdbc.update("""
            INSERT dbo.ShowtimePrice (ShowtimeID,SeatTypeID,UnitPrice)
            SELECT s.ShowtimeID,t.SeatTypeID,p.Price FROM dbo.Showtime s CROSS JOIN dbo.SeatType t
            JOIN (VALUES (N'Thường',80000),(N'VIP',100000),(N'Đôi',180000)) p(Name,Price) ON p.Name=t.Name
            WHERE """ + (show == null ? " s.StartAt>? AND s.Status<>'CANCELLED'" : " s.ShowtimeID=?") +
            " AND NOT EXISTS (SELECT 1 FROM dbo.ShowtimePrice existing WHERE existing.ShowtimeID=s.ShowtimeID AND existing.SeatTypeID=t.SeatTypeID)",
            show == null ? futureFrom : show);
    }

    public void inventory(long show) {
        jdbc.update("""
            INSERT dbo.ShowtimeSeat (ShowtimeID,SeatID,RoomID,SeatTypeID,SeatCodeSnapshot,Status)
            SELECT s.ShowtimeID,p.SeatID,p.RoomID,p.SeatTypeID,p.SeatCode,'AVAILABLE'
            FROM dbo.Showtime s JOIN dbo.Seat p ON p.RoomID=s.RoomID
            WHERE s.ShowtimeID=? AND NOT EXISTS
                (SELECT 1 FROM dbo.ShowtimeSeat x WHERE x.ShowtimeID=s.ShowtimeID AND x.SeatID=p.SeatID)
            """, show);
    }

    public List<Seat> seats(long show) {
        return jdbc.query("""
            SELECT a.ShowtimeSeatID,b.ShowtimeSeatID,a.SeatCodeSnapshot,b.SeatCodeSnapshot,
              p.RowLabel,p.SeatNumber,t.Name,price.UnitPrice,
              CASE WHEN a.Status='SOLD' OR b.Status='SOLD' THEN 'SOLD'
                   WHEN p.Status='INACTIVE' OR p2.Status='INACTIVE' OR a.Status='BLOCKED' OR b.Status='BLOCKED'
                        OR (c.FirstSeatID IS NOT NULL AND b.ShowtimeSeatID IS NULL) OR price.UnitPrice IS NULL THEN 'BLOCKED'
                   WHEN a.Status='HELD' OR b.Status='HELD' THEN 'HELD' ELSE 'AVAILABLE' END,
              a.CurrentHoldBookingID,a.HoldExpiresAt
            FROM dbo.ShowtimeSeat a JOIN dbo.Showtime show ON show.ShowtimeID=a.ShowtimeID AND show.RoomID=a.RoomID JOIN dbo.Seat p ON p.SeatID=a.SeatID
            JOIN dbo.SeatType t ON t.SeatTypeID=a.SeatTypeID
            LEFT JOIN dbo.ShowtimePrice price ON price.ShowtimeID=a.ShowtimeID AND price.SeatTypeID=a.SeatTypeID
            LEFT JOIN dbo.RoomCouple c ON c.FirstSeatID=a.SeatID
            LEFT JOIN dbo.ShowtimeSeat b ON b.ShowtimeID=a.ShowtimeID AND b.SeatID=c.SecondSeatID
            LEFT JOIN dbo.Seat p2 ON p2.SeatID=c.SecondSeatID
            WHERE a.ShowtimeID=? AND NOT EXISTS (SELECT 1 FROM dbo.RoomCouple other WHERE other.SecondSeatID=a.SeatID)
            ORDER BY p.RowLabel,p.SeatNumber
            """, (rs, i) -> new Seat(rs.getLong(1), rs.getObject(2, Long.class),
                rs.getString(4) == null ? rs.getString(3) : rs.getString(3) + "–" + rs.getString(4),
                rs.getString(5), rs.getInt(6), rs.getString(7), rs.getBigDecimal(8), rs.getString(9),
                rs.getObject(10, Long.class), rs.getObject(11, LocalDateTime.class)), show);
    }

    public Hold hold(long id) {
        return jdbc.query(HOLD + " WHERE BookingID=?", READ_HOLD, id).stream().findFirst().orElse(null);
    }

    public Hold active(long owner, long show, LocalDateTime now) {
        return jdbc.query(HOLD + " WHERE AccountID=? AND ShowtimeID=? AND Status='PENDING_PAYMENT' AND HoldExpiresAt>? ORDER BY BookingID",
            READ_HOLD, owner, show, now).stream().findFirst().orElse(null);
    }

    public List<Long> selection(long booking) {
        return jdbc.queryForList("""
            SELECT bs.ShowtimeSeatID FROM dbo.BookingSeat bs
            JOIN dbo.ShowtimeSeat ss ON ss.ShowtimeSeatID=bs.ShowtimeSeatID
            WHERE bs.BookingID=? AND NOT EXISTS (SELECT 1 FROM dbo.RoomCouple c WHERE c.SecondSeatID=ss.SeatID)
            ORDER BY bs.ShowtimeSeatID
            """, Long.class, booking);
    }

    public List<Hold> expired(LocalDateTime now, Long show) {
        return jdbc.query((show == null ? HOLD.replace("SELECT ", "SELECT TOP (100) ") : HOLD) +
            " WHERE Status='PENDING_PAYMENT' AND HoldExpiresAt<=? " + (show == null ? "" : " AND ShowtimeID=?") + " ORDER BY HoldExpiresAt",
            READ_HOLD, show == null ? new Object[]{now} : new Object[]{now, show});
    }

    public long create(long owner, long show, BigDecimal total, LocalDateTime now, LocalDateTime expires) {
        return jdbc.queryForObject("""
            INSERT dbo.Booking (BookingCode,AccountID,ShowtimeID,TotalAmount,Currency,Status,HoldExpiresAt,HoldGeneration,CreatedAt)
            OUTPUT inserted.BookingID
            VALUES (NEWID(),?,?,?,'VND','PENDING_PAYMENT',?,1,?)
            """, Long.class, owner, show, total, expires, now);
    }

    public void replace(Hold hold, BigDecimal total) {
        release(hold);
        jdbc.update("DELETE FROM dbo.BookingSeat WHERE BookingID=? AND HoldGeneration=?", hold.id(), hold.generation());
        jdbc.update("UPDATE dbo.Booking SET TotalAmount=?+(SELECT COALESCE(SUM(LineAmount),0) FROM dbo.BookingFood WHERE BookingID=?),HoldGeneration=HoldGeneration+1 WHERE BookingID=? AND HoldGeneration=?",
            total, hold.id(), hold.id(), hold.generation());
    }

    public void reserve(Hold hold, Seat seat) {
        reservePosition(hold, seat.id(), seat.price());
        if (seat.second() != null) reservePosition(hold, seat.second(), BigDecimal.ZERO);
    }

    private void reservePosition(Hold hold, long id, BigDecimal price) {
        jdbc.update("""
            INSERT dbo.BookingSeat (BookingID,ShowtimeID,ShowtimeSeatID,SeatCodeSnapshot,SeatTypeNameSnapshot,UnitPriceSnapshot,HoldGeneration)
            SELECT ?,ss.ShowtimeID,ss.ShowtimeSeatID,ss.SeatCodeSnapshot,t.Name,?,?
            FROM dbo.ShowtimeSeat ss JOIN dbo.SeatType t ON t.SeatTypeID=ss.SeatTypeID WHERE ss.ShowtimeSeatID=?
            """, hold.id(), price, hold.generation(), id);
        int updated = jdbc.update("""
            UPDATE dbo.ShowtimeSeat SET Status='HELD',CurrentHoldBookingID=?,CurrentHoldGeneration=?,HoldExpiresAt=?
            WHERE ShowtimeSeatID=? AND ShowtimeID=? AND Status='AVAILABLE'
            """, hold.id(), hold.generation(), hold.expiry(), id, hold.show());
        if (updated != 1) throw new IllegalStateException("Seat changed under scheduling lock");
    }

    public void release(Hold hold) {
        jdbc.update("""
            UPDATE dbo.ShowtimeSeat SET Status='AVAILABLE',CurrentHoldBookingID=NULL,CurrentHoldGeneration=NULL,HoldExpiresAt=NULL
            WHERE ShowtimeID=? AND Status='HELD' AND CurrentHoldBookingID=? AND CurrentHoldGeneration=?
            """, hold.show(), hold.id(), hold.generation());
    }

    public void finish(Hold hold, boolean expired, LocalDateTime now) {
        release(hold);
        jdbc.update("UPDATE dbo.Booking SET Status=?,CancelledAt=? WHERE BookingID=? AND HoldGeneration=? AND Status='PENDING_PAYMENT'",
            expired ? "EXPIRED" : "CANCELLED", expired ? null : now, hold.id(), hold.generation());
    }

    public boolean paymentStarted(long booking) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM dbo.PaymentAttempt WHERE BookingID=? AND Status IN ('PENDING','UNKNOWN','SUCCEEDED')", Integer.class, booking) > 0;
    }

    public Retry retry(long owner, UUID key) {
        return jdbc.query("""
            SELECT RequestHash,BookingID FROM dbo.IdempotencyRequest
            WHERE AccountID=? AND Operation='SEAT_HOLD' AND RequestKey=CAST(? AS uniqueidentifier)
            """, (rs, i) -> new Retry(rs.getBytes(1), rs.getLong(2)), owner, key.toString()).stream().findFirst().orElse(null);
    }

    public void remember(long owner, UUID key, byte[] hash, long booking) {
        jdbc.update("""
            INSERT dbo.IdempotencyRequest (AccountID,Operation,RequestKey,RequestHash,BookingID)
            VALUES (?,'SEAT_HOLD',CAST(? AS uniqueidentifier),?,?)
            """, owner, key.toString(), hash, booking);
    }
}
