package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.rooms.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public class JdbcRoomStore implements RoomStore {
    @org.springframework.beans.factory.annotation.Autowired private java.time.Clock reportingClock;
    private final JdbcTemplate jdbc;
    public JdbcRoomStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Rooms.RoomView> list() {
        return jdbc.query("""
            SELECT RoomID, Name, Status FROM dbo.Room
            WHERE Name IN (N'Phòng 01',N'Phòng 02',N'Phòng 03',N'Phòng 04',N'Phòng 05',N'Phòng 06',N'Phòng 07')
            ORDER BY Name
            """, (rs, i) -> new Rooms.RoomView(rs.getString(1), rs.getString(2), "ACTIVE".equals(rs.getString(3))));
    }

    public List<Rooms.Position> positions(long room) {
        return jdbc.query("""
            SELECT s.SeatID, p.SeatID, s.RowLabel, s.SeatNumber, s.SeatCode, p.SeatCode, t.Name,
                CASE WHEN s.Status='ACTIVE' AND (p.SeatID IS NULL OR p.Status='ACTIVE') THEN 1 ELSE 0 END
            FROM dbo.Seat s JOIN dbo.SeatType t ON t.SeatTypeID=s.SeatTypeID
            LEFT JOIN dbo.RoomCouple c ON c.FirstSeatID=s.SeatID
            LEFT JOIN dbo.Seat p ON p.SeatID=c.SecondSeatID
            WHERE s.RoomID=? AND NOT EXISTS (SELECT 1 FROM dbo.RoomCouple x WHERE x.SecondSeatID=s.SeatID)
            ORDER BY s.RowLabel,s.SeatNumber
            """, (rs, i) -> new Rooms.Position(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                rs.getString(5), rs.getString(6), rs.getString(7), rs.getBoolean(8)), room);
    }

    public List<String> blockingShows(long room, LocalDateTime now) {
        return jdbc.query("SELECT TOP (10) ShowtimeID FROM dbo.Showtime WHERE RoomID=? AND Status<>'CANCELLED' AND EndAt>? ORDER BY StartAt",
            (rs, i) -> rs.getString(1), room, now);
    }

    public boolean hasReservations(long first, Long second, LocalDateTime now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT CAST(CASE WHEN EXISTS (
              SELECT 1 FROM dbo.ShowtimeSeat ss JOIN dbo.Showtime s ON s.ShowtimeID=ss.ShowtimeID
              WHERE ss.SeatID IN (?,?) AND s.Status<>'CANCELLED' AND s.EndAt>?
                AND ((ss.Status='HELD' AND ss.HoldExpiresAt>?) OR EXISTS (
                    SELECT 1 FROM dbo.Ticket t
                    WHERE t.BookingSeatID=ss.CurrentBookingSeatID AND t.Status='VALID'
                ))
            ) THEN 1 ELSE 0 END AS bit)
            """, Boolean.class, first, second == null ? first : second, now, now));
    }

    public void changeRoom(long room, boolean active) {
        jdbc.update("UPDATE dbo.Room SET Status=? WHERE RoomID=?", active ? "ACTIVE" : "INACTIVE", room);
    }

    public List<Long> publicShows(long room, LocalDateTime now) {
        return jdbc.queryForList("SELECT ShowtimeID FROM dbo.Showtime WHERE RoomID=? AND Status='OPEN' AND EndAt>?", Long.class, room, now);
    }

    public void changeSeats(long first, Long second, boolean active) {
        String status=active?"ACTIVE":"INACTIVE";
        int changed=jdbc.update("UPDATE dbo.Seat SET Status=? WHERE SeatID IN (?,?) AND Status<>?",status,first,second==null?first:second,status);
        if(changed>0)jdbc.update("UPDATE dbo.Showtime SET SalesCapacitySnapshot=NULL,CapacityCapturedAt=NULL,CapacityGeneration=CapacityGeneration+1 WHERE EndAt>? AND RoomID IN (SELECT RoomID FROM dbo.Seat WHERE SeatID=?)",java.time.LocalDateTime.ofInstant(reportingClock.instant(),java.time.ZoneOffset.UTC),first);
    }
}
