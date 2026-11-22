package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.payment.OrderStore;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOrderStore implements OrderStore {
    private final JdbcTemplate jdbc;
    public JdbcOrderStore(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static final String JOIN="""
        FROM dbo.Booking b JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID
        JOIN dbo.Movie m ON m.MovieID=s.MovieID JOIN dbo.Room room ON room.RoomID=s.RoomID
        """;
    // SucceededAt records a verified receipt, including late/excess payments. Refunds do not erase it.
    private static final String PAID="EXISTS (SELECT 1 FROM dbo.PaymentAttempt paid WHERE paid.BookingID=b.BookingID AND paid.SucceededAt IS NOT NULL)";
    private static final String UPCOMING="""
        b.Status='CONFIRMED' AND s.StartAt>? AND EXISTS (
          SELECT 1 FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID
          WHERE bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration AND t.Status='VALID')
        """;
    private static final String SELECT="""
        SELECT b.BookingID,b.BookingCode,COALESCE(b.MovieTitleSnapshot,m.Title),
          CASE WHEN m.Status='PUBLISHED' AND m.PosterUrl IS NOT NULL THEN CONCAT('/api/movie-assets/',m.PosterUrl) END,
          COALESCE(b.RoomNameSnapshot,room.Name),s.StartAt,b.Status,
          (SELECT TOP(1) p.Status FROM dbo.PaymentAttempt p WHERE p.BookingID=b.BookingID
            ORDER BY CASE WHEN p.PaymentAttemptID=b.ConfirmingPaymentAttemptID THEN 0 ELSE 1 END,p.PaymentAttemptID DESC),
          (SELECT CASE MAX(CASE r.Status WHEN 'UNKNOWN' THEN 5 WHEN 'PROCESSING' THEN 4 WHEN 'PENDING' THEN 3
             WHEN 'FAILED' THEN 2 WHEN 'SUCCEEDED' THEN 1 END)
             WHEN 5 THEN 'UNKNOWN' WHEN 4 THEN 'PROCESSING' WHEN 3 THEN 'PENDING' WHEN 2 THEN 'FAILED' WHEN 1 THEN 'SUCCEEDED' END
           FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID WHERE p.BookingID=b.BookingID),
          b.TotalAmount,CASE WHEN b.MovieTitleSnapshot IS NULL OR b.RoomNameSnapshot IS NULL THEN 1 ELSE 0 END,s.EndAt
        """;
    private static final RowMapper<Header> HEADER=(r,i)->new Header(r.getString(1),r.getString(2),r.getString(3),r.getString(4),
        r.getString(5),r.getObject(6,LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getString(7),r.getString(8),r.getString(9),r.getBigDecimal(10),r.getBoolean(11),r.getObject(12,LocalDateTime.class).toInstant(ZoneOffset.UTC));
    public Header header(long owner,long booking) {
        return jdbc.query(SELECT+JOIN+" WHERE b.AccountID=? AND b.BookingID=?",HEADER,owner,booking).stream().findFirst().orElse(null);
    }
    public Slice page(long owner,String tab,int page,int size,Instant now) {
        String filter=switch(tab) {
            case "UPCOMING"->" AND ("+UPCOMING+")";
            case "HISTORY"->" AND NOT ("+UPCOMING+")";
            default->"";
        };
        String where=" WHERE b.AccountID=? AND "+PAID+filter;
        var args=new ArrayList<Object>();args.add(owner);
        if(!"ALL".equals(tab)) args.add(LocalDateTime.ofInstant(now,ZoneOffset.UTC));
        long total=jdbc.queryForObject("SELECT COUNT_BIG(*) "+JOIN+where,Long.class,args.toArray());
        args.add(page*size);args.add(size);
        var items=jdbc.query(SELECT+JOIN+where+" ORDER BY b.CreatedAt DESC,b.BookingID DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",HEADER,args.toArray());
        return new Slice(items,total);
    }
    public void seats(List<String> bookings,Map<String,List<Seat>> target) {
        if(bookings.isEmpty()) return;
        String marks=String.join(",",Collections.nCopies(bookings.size(),"?"));
        jdbc.query("""
            SELECT bs.BookingID,bs.SeatCodeSnapshot,bs.SeatTypeNameSnapshot,bs.UnitPriceSnapshot,t.Status
            FROM dbo.BookingSeat bs JOIN dbo.Booking b ON b.BookingID=bs.BookingID
            LEFT JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID
            WHERE bs.HoldGeneration=b.HoldGeneration AND bs.BookingID IN (
            """+marks+") ORDER BY bs.BookingSeatID",r->{
                target.computeIfAbsent(r.getString(1),key->new ArrayList<>()).add(new Seat(r.getString(2),r.getString(3),r.getBigDecimal(4),r.getString(5)));
            },bookings.toArray());
    }
    public List<Food> foods(long booking) {
        return jdbc.query("SELECT ProductNameSnapshot,Quantity,UnitPriceSnapshot FROM dbo.BookingFood WHERE BookingID=? ORDER BY BookingFoodID",
            (r,i)->new Food(r.getString(1),r.getInt(2),r.getBigDecimal(3)),booking);
    }
}
