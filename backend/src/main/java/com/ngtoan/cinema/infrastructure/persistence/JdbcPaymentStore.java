package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.booking.SeatHoldStore.Hold;
import com.ngtoan.cinema.application.payment.PaymentStore;
import com.ngtoan.cinema.application.payment.RefundStore;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPaymentStore implements PaymentStore {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;
    private static final String COLUMNS = "PaymentAttemptID,BookingID,MerchantReference,Amount,Status,CreatedAt,RequestIp,CheckCount,CheckoutGeneration,CheckoutFoodRevision,PayTxnRef,PayCreateDate,PayTmnCode";
    private static final RowMapper<Attempt> MAPPER = (rs,i) -> new Attempt(rs.getLong(1),rs.getLong(2),
        rs.getString(11)!=null?rs.getString(11):rs.getString(3).replace("-", "").toLowerCase(java.util.Locale.ROOT),rs.getBigDecimal(4),rs.getString(5),
        rs.getObject(6,LocalDateTime.class),rs.getString(7),rs.getInt(8),rs.getObject(9,Integer.class),rs.getObject(10,Long.class),rs.getString(12),rs.getString(13));
    private final JdbcTemplate jdbc;
    private final RefundStore refunds;
    public JdbcPaymentStore(JdbcTemplate jdbc,RefundStore refunds) { this.jdbc=jdbc; this.refunds=refunds; }

    public void captureCheckout(long payment,String reference,String date,String merchant) {
        int changed=jdbc.update("""
            UPDATE dbo.PaymentAttempt SET PayTxnRef=?,PayCreateDate=?,PayTmnCode=?
            WHERE PaymentAttemptID=? AND (PayTxnRef IS NULL OR
              (PayTxnRef COLLATE Latin1_General_100_BIN2=? AND PayCreateDate=? AND PayTmnCode COLLATE Latin1_General_100_BIN2=?))
            """,reference,date,merchant,payment,reference,date,merchant);
        if(changed!=1) throw new com.ngtoan.cinema.application.movies.Movies.Failure(409,"payment_config_changed",
            "Thông tin PAY đã thay đổi. Cần kiểm tra giao dịch hiện có.");
    }

    public Attempt find(String reference) {
        return jdbc.query("SELECT "+COLUMNS+" FROM dbo.PaymentAttempt WHERE MerchantReference=CONVERT(uniqueidentifier,?) AND Provider='VNPAY'",
            MAPPER,uuid(reference)).stream().findFirst().orElse(null);
    }

    public Attempt latest(long booking) {
        return jdbc.query("SELECT TOP(1) "+COLUMNS+" FROM dbo.PaymentAttempt WHERE BookingID=? AND Provider='VNPAY' ORDER BY PaymentAttemptID DESC",
            MAPPER,booking).stream().findFirst().orElse(null);
    }

    public boolean unresolved(long booking) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM dbo.PaymentAttempt WHERE BookingID=? AND Status IN ('PENDING','UNKNOWN','SUCCEEDED')",
            Integer.class,booking)>0;
    }

    public Attempt create(long booking,String reference,BigDecimal amount,LocalDateTime now,String ip,int generation,long revision) {
        jdbc.update("""
            INSERT dbo.PaymentAttempt(BookingID,Provider,MerchantReference,Amount,Currency,Status,CreatedAt,NextCheckAt,RequestIp,CheckoutGeneration,CheckoutFoodRevision)
            VALUES(?,'VNPAY',CONVERT(uniqueidentifier,?),?,'VND','PENDING',?,?,?,?,?)
            """,booking,uuid(reference),amount,now,now.plusMinutes(1),ip,generation,revision);
        return find(reference);
    }

    public List<Attempt> due(LocalDateTime now) {
        return jdbc.query("SELECT TOP(10) "+COLUMNS+" FROM dbo.PaymentAttempt WHERE Provider='VNPAY' AND Status IN ('PENDING','UNKNOWN') AND NextCheckAt<=? ORDER BY NextCheckAt,PaymentAttemptID",
            MAPPER,now);
    }

    public boolean claimManualCheck(long id,LocalDateTime now) {
        return jdbc.update("""
            UPDATE dbo.PaymentAttempt SET Status='UNKNOWN',LastCheckedAt=?,NextCheckAt=?,CheckCount=CheckCount+1
            WHERE PaymentAttemptID=? AND (LastCheckedAt IS NULL OR LastCheckedAt<=?)
            """,now,now.plusMinutes(1),id,now.minusSeconds(30))==1;
    }

    public void check(Attempt attempt,LocalDateTime now,LocalDateTime next) {
        var before=audits.snapshot("PaymentAttempt",attempt.id());
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status='UNKNOWN',LastCheckedAt=?,NextCheckAt=?,CheckCount=CheckCount+1 WHERE PaymentAttemptID=?",
            now,next,attempt.id());
        audits.changed(null,"PAYMENT_UNKNOWN","PaymentAttempt",attempt.id(),before);
    }

    public void result(long id,boolean success,String providerRef,LocalDateTime now) {
        var before=audits.snapshot("PaymentAttempt",id);
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status=?,ProviderReference=?,SucceededAt=?,NextCheckAt=NULL WHERE PaymentAttemptID=?",
            success?"SUCCEEDED":"FAILED",providerRef,success?now:null,id);
        audits.changed(null,success?"PAYMENT_SUCCEEDED":"PAYMENT_FAILED","PaymentAttempt",id,before);
    }

    public boolean seatsIntact(Hold hold,LocalDateTime now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT CAST(CASE WHEN COUNT(*) BETWEEN 1 AND 8 AND COUNT(*)=COUNT(ss.ShowtimeSeatID)
              AND COUNT(*)=(SELECT COUNT(*) FROM dbo.ShowtimeSeat WHERE CurrentHoldBookingID=?)
              THEN 1 ELSE 0 END AS bit)
            FROM dbo.BookingSeat bs
            LEFT JOIN dbo.ShowtimeSeat ss ON ss.ShowtimeSeatID=bs.ShowtimeSeatID AND ss.ShowtimeID=?
              AND ss.Status='HELD' AND ss.CurrentHoldBookingID=bs.BookingID
              AND ss.CurrentHoldGeneration=bs.HoldGeneration AND ss.HoldExpiresAt>?
            WHERE bs.BookingID=? AND bs.HoldGeneration=?
            """,Boolean.class,hold.id(),hold.show(),now,hold.id(),hold.generation()));
    }

    public void confirm(Hold hold,Attempt attempt,LocalDateTime now) {
        var before=audits.snapshot("Booking",hold.id());
        jdbc.update("""
            UPDATE ss SET Status='SOLD',CurrentBookingSeatID=bs.BookingSeatID,
                CurrentHoldBookingID=NULL,CurrentHoldGeneration=NULL,HoldExpiresAt=NULL
            FROM dbo.ShowtimeSeat ss JOIN dbo.BookingSeat bs ON bs.ShowtimeSeatID=ss.ShowtimeSeatID
            WHERE bs.BookingID=? AND bs.HoldGeneration=? AND ss.CurrentHoldBookingID=? AND ss.CurrentHoldGeneration=?
            """,hold.id(),hold.generation(),hold.id(),hold.generation());
        jdbc.update("""
            INSERT dbo.Ticket(BookingSeatID,TicketCode,Status,IssuedAt)
            SELECT BookingSeatID,NEWID(),'VALID',? FROM dbo.BookingSeat WHERE BookingID=? AND HoldGeneration=?
            """,now,hold.id(),hold.generation());
        jdbc.update("UPDATE dbo.Booking SET Status='CONFIRMED',ConfirmedAt=?,ConfirmingPaymentAttemptID=? WHERE BookingID=?",now,attempt.id(),hold.id());
        jdbc.update("""
            UPDATE b SET MovieTitleSnapshot=m.Title,RoomNameSnapshot=r.Name
            FROM dbo.Booking b JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID
            JOIN dbo.Movie m ON m.MovieID=s.MovieID JOIN dbo.Room r ON r.RoomID=s.RoomID
            WHERE b.BookingID=?
            """,hold.id());
        jdbc.update("""
            INSERT dbo.OutboxEvent(EventID,EventType,AggregateType,AggregateReference,Payload,Status,AttemptCount,AvailableAt)
            VALUES(NEWID(),'PAYMENT_SEATS_SOLD','Showtime',?,?,'PENDING',0,?)
            """,Long.toString(hold.show()),"{\"showtime\":"+hold.show()+"}",now);
        audits.changed(null,"BOOKING_CONFIRMED","Booking",hold.id(),before);
    }

    public Attempt confirming(long booking) {
        return jdbc.query("SELECT "+COLUMNS+" FROM dbo.PaymentAttempt WHERE PaymentAttemptID="
            +"(SELECT ConfirmingPaymentAttemptID FROM dbo.Booking WHERE BookingID=?) AND BookingID=?",
            MAPPER,booking,booking).stream().findFirst().orElse(null);
    }

    public void cancel(Hold hold,LocalDateTime now) {
        var before=audits.snapshot("Booking",hold.id());
        jdbc.update("""
            UPDATE t SET Status='VOID',VoidedAt=?
            FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID
            WHERE bs.BookingID=? AND t.Status='VALID'
            """,now,hold.id());
        jdbc.update("""
            UPDATE ss SET Status=CASE WHEN s.Status='INACTIVE' THEN 'BLOCKED' ELSE 'AVAILABLE' END,CurrentBookingSeatID=NULL
            FROM dbo.ShowtimeSeat ss JOIN dbo.BookingSeat bs ON bs.BookingSeatID=ss.CurrentBookingSeatID
            JOIN dbo.Seat s ON s.SeatID=ss.SeatID
            WHERE bs.BookingID=? AND ss.ShowtimeID=? AND ss.Status='SOLD'
            """,hold.id(),hold.show());
        jdbc.update("UPDATE dbo.Booking SET Status='CANCELLED',CancelledAt=? WHERE BookingID=?",now,hold.id());
        audits.changed(hold.owner(),"BOOKING_CANCELLED","Booking",hold.id(),before);
    }

    public RefundStore.Refund cancellation(long booking) {
        return refunds.cancellation(booking);
    }

    public void refund(Attempt attempt,String reason) {
        Long refundId=jdbc.queryForObject("INSERT dbo.Refund(PaymentAttemptID,RefundCode,Reason,Amount,Currency,Status) OUTPUT inserted.RefundID VALUES(?,NEWID(),?,?,'VND','PENDING')",Long.class,
            attempt.id(),reason,attempt.amount());
        audits.changed(null,"REFUND_CREATED","Refund",refundId,java.util.Map.of());
    }

    public String refundState(long booking) {
        return jdbc.queryForObject("""
            SELECT CASE MAX(CASE r.Status WHEN 'UNKNOWN' THEN 5 WHEN 'PROCESSING' THEN 4
              WHEN 'PENDING' THEN 3 WHEN 'FAILED' THEN 2 WHEN 'SUCCEEDED' THEN 1 END)
              WHEN 5 THEN 'UNKNOWN' WHEN 4 THEN 'PROCESSING' WHEN 3 THEN 'PENDING'
              WHEN 2 THEN 'FAILED' WHEN 1 THEN 'SUCCEEDED' END
            FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID
            WHERE p.BookingID=? AND r.Reason IN ('LATE_PAYMENT','EXCESS_PAYMENT')
            """,String.class,booking);
    }

    public List<Ticket> tickets(long booking) {
        return jdbc.query("""
            SELECT t.TicketCode,bs.SeatCodeSnapshot,t.Status FROM dbo.Ticket t
            JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.BookingID=? ORDER BY bs.BookingSeatID
            """,(rs,i)->new Ticket(rs.getString(1),rs.getString(2),rs.getString(3)),booking);
    }

    private static String uuid(String ref) {
        return ref.substring(0,8)+"-"+ref.substring(8,12)+"-"+ref.substring(12,16)+"-"+ref.substring(16,20)+"-"+ref.substring(20);
    }
}
