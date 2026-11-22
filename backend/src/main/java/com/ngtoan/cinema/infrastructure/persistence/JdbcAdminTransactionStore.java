package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.payment.AdminTransactionStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAdminTransactionStore implements AdminTransactionStore {
    private static final String BOOKING_JOINS = """
        JOIN dbo.Account a ON a.AccountID=b.AccountID
        JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID
        JOIN dbo.Movie m ON m.MovieID=s.MovieID
        JOIN dbo.Room room ON room.RoomID=s.RoomID
        """;
    private final JdbcTemplate jdbc;
    public JdbcAdminTransactionStore(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    public List<Row> list(Kind kind,Long id,Long booking,Long account,Long before,int limit) {
        String key;
        String columns;
        String from;
        switch (kind) {
            case BOOKINGS -> {
                key="b.BookingID";
                columns="b.BookingCode,b.Status,b.CreatedAt,b.TotalAmount,NULL,NULL,NULL,b.ConfirmedAt,CAST(NULL AS datetime2),CAST(NULL AS datetime2)";
                from="dbo.Booking b ";
            }
            case TICKETS -> {
                key="t.TicketID";
                columns="t.TicketCode,t.Status,t.IssuedAt,bs.UnitPriceSnapshot,bs.SeatCodeSnapshot,NULL,NULL,CAST(NULL AS datetime2),CAST(NULL AS datetime2),t.VoidedAt";
                from="dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID JOIN dbo.Booking b ON b.BookingID=bs.BookingID ";
            }
            case PAYMENTS -> {
                key="p.PaymentAttemptID";
                columns="p.MerchantReference,p.Status,p.CreatedAt,p.Amount,NULL,p.Provider,p.ProviderReference,p.SucceededAt,p.LastCheckedAt,CAST(NULL AS datetime2)";
                from="dbo.PaymentAttempt p JOIN dbo.Booking b ON b.BookingID=p.BookingID ";
            }
            default -> throw new IllegalArgumentException("Unsupported transaction kind");
        }
        var sql=new StringBuilder("SELECT ");
        var args=new ArrayList<Object>();
        if (limit>0) {
            sql.append("TOP (?) ");
            args.add(limit);
        }
        sql.append(key).append(",b.BookingID,b.BookingCode,a.AccountID,a.FullName,a.Status,m.Title,room.Name,s.StartAt,")
            .append(columns).append(" FROM ").append(from).append(BOOKING_JOINS).append(" WHERE 1=1");
        filter(sql,args,key+"=?",id);
        filter(sql,args,"b.BookingID=?",booking);
        filter(sql,args,"b.AccountID=?",account);
        filter(sql,args,key+"<?",before);
        sql.append(" ORDER BY ").append(key).append(" DESC");
        return jdbc.query(sql.toString(),JdbcAdminTransactionStore::map,args.toArray());
    }

    public List<Line> lines(long booking) {
        return jdbc.query("""
            SELECT CONCAT(N'Ghế ',bs.SeatCodeSnapshot),bs.SeatTypeNameSnapshot,1,bs.UnitPriceSnapshot
            FROM dbo.BookingSeat bs JOIN dbo.Booking b ON b.BookingID=bs.BookingID
            WHERE bs.BookingID=? AND bs.HoldGeneration=b.HoldGeneration
            UNION ALL
            SELECT ProductNameSnapshot,N'Bắp & nước',Quantity,LineAmount FROM dbo.BookingFood WHERE BookingID=?
            """,(rs,i)->new Line(rs.getString(1),rs.getString(2),rs.getInt(3),rs.getBigDecimal(4)),booking,booking);
    }

    private static void filter(StringBuilder sql,List<Object> args,String predicate,Long value) {
        if (value!=null) {
            sql.append(" AND ").append(predicate);
            args.add(value);
        }
    }

    private static Row map(ResultSet rs,int index) throws SQLException {
        return new Row(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),
            rs.getString(6),rs.getString(7),rs.getString(8),instant(rs,9),rs.getString(10),rs.getString(11),
            instant(rs,12),rs.getBigDecimal(13),rs.getString(14),rs.getString(15),rs.getString(16),
            instant(rs,17),instant(rs,18),instant(rs,19));
    }

    private static Instant instant(ResultSet rs,int column) throws SQLException {
        var time=rs.getTimestamp(column,java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")));
        return time==null?null:time.toInstant();
    }
}
