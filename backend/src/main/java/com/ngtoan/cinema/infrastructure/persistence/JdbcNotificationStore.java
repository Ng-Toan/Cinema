package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.notifications.*;
import java.time.*;
import java.util.*;
import jakarta.persistence.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcNotificationStore implements NotificationStore {
    private final JdbcTemplate jdbc;@PersistenceContext private EntityManager em;
    public JdbcNotificationStore(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public void lock(boolean write){em.createNativeQuery("SELECT TOP(1) NotificationID FROM dbo.Notification").getResultList();em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource='Cinema.Notifications',@LockMode=:mode,@LockOwner='Transaction',@LockTimeout=10000; IF @r<0 THROW 51019,'Notifications busy',1;").setParameter("mode",write?"Exclusive":"Shared").executeUpdate();}
    public Context booking(long id){return jdbc.query("""
        SELECT b.AccountID,b.BookingID,COALESCE(b.MovieTitleSnapshot,m.Title),b.TotalAmount,
          (SELECT COUNT(*) FROM dbo.BookingSeat bs JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID
             WHERE bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration AND bs.UnitPriceSnapshot>0 AND t.Status='VALID'),b.CancelReason
        FROM dbo.Booking b JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID JOIN dbo.Movie m ON m.MovieID=s.MovieID WHERE b.BookingID=?
        """,(r,i)->new Context(r.getLong(1),r.getLong(2),r.getString(3),r.getBigDecimal(4),r.getInt(5),r.getString(6)),id).stream().findFirst().orElse(null);}
    public Context refund(long id){return jdbc.query("SELECT b.AccountID,b.BookingID,r.Amount FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE r.RefundID=?",(r,i)->new Context(r.getLong(1),r.getLong(2),"",r.getBigDecimal(3),0,null),id).stream().findFirst().orElse(null);}
    public List<Context> cancelledShow(long show){return jdbc.query("SELECT b.AccountID,b.BookingID,COALESCE(b.MovieTitleSnapshot,m.Title),b.TotalAmount,s.CancellationReason FROM dbo.Booking b JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID JOIN dbo.Movie m ON m.MovieID=s.MovieID WHERE s.ShowtimeID=? AND s.Status='CANCELLED' AND b.Status='CONFIRMED' AND EXISTS(SELECT 1 FROM dbo.BookingSeat bs JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID WHERE bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration AND t.Status='VALID') AND EXISTS(SELECT 1 FROM dbo.PaymentAttempt p WHERE p.BookingID=b.BookingID AND p.SucceededAt IS NOT NULL)",(r,i)->new Context(r.getLong(1),r.getLong(2),r.getString(3),r.getBigDecimal(4),0,r.getString(5)),show);}
    public void emit(UUID event,String kind,String title,String content,String targetType,String reference,String category,boolean action,Long booking,Long owner,boolean admins,Long actor){
        if(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.OutboxEvent WHERE EventID=CONVERT(uniqueidentifier,?)",Integer.class,event.toString())>0)return;
        jdbc.update("INSERT dbo.OutboxEvent(EventID,EventType,AggregateType,AggregateReference,Payload,Status,AvailableAt) VALUES(CONVERT(uniqueidentifier,?),'NOTIFICATIONS_CHANGED','Notification',?,?,'PENDING',SYSUTCDATETIME())",event.toString(),event.toString(),"{\"actor\":"+(actor==null?"null":"\""+actor+"\"")+"}");
        String recipient=admins?"Role='ADMIN' AND Status='ACTIVE'":"AccountID=?";
        var args=new ArrayList<Object>(Arrays.asList(booking,event.toString(),kind,content,title,targetType,reference,category,action));if(!admins)args.add(owner);
        jdbc.update("INSERT dbo.Notification(AccountID,BookingID,SourceEventID,Kind,Content,Title,TargetType,TargetReference,Category,NeedsAction) SELECT AccountID,?,CONVERT(uniqueidentifier,?),?,?,?,?,?,?,? FROM dbo.Account WHERE "+recipient,args.toArray());
    }
    public Notifications.Summary summary(long account){return jdbc.queryForObject("SELECT COUNT_BIG(CASE WHEN ReadAt IS NULL THEN 1 END),COALESCE(MAX(NotificationID),0) FROM dbo.Notification WHERE AccountID=?",(r,i)->new Notifications.Summary(r.getLong(1),r.getString(2)),account);}
    private static String where(boolean unread,String group){return " WHERE AccountID=?"+(unread?" AND ReadAt IS NULL":"")+(group.equals("ALL")?"":group.equals("ACTION")?" AND NeedsAction=1":" AND Category=?");}
    private static ArrayList<Object> args(long account,String group){var a=new ArrayList<Object>();a.add(account);if(!Set.of("ALL","ACTION").contains(group))a.add(group);return a;}
    public long count(long account,boolean unread,String group){return jdbc.queryForObject("SELECT COUNT_BIG(*) FROM dbo.Notification"+where(unread,group),Long.class,args(account,group).toArray());}
    public List<Notifications.Item> list(long account,boolean unread,String group,int page,int size){var a=args(account,group);a.add(page*size);a.add(size);return jdbc.query("SELECT NotificationID,Kind,Title,Content,TargetType,TargetReference,Category,NeedsAction,CreatedAt,ReadAt FROM dbo.Notification"+where(unread,group)+" ORDER BY CreatedAt DESC,NotificationID DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",(r,i)->new Notifications.Item(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getBoolean(8),instant(r,9),instant(r,10)),a.toArray());}
    private static Instant instant(java.sql.ResultSet r,int index)throws java.sql.SQLException{var t=r.getObject(index,LocalDateTime.class);return t==null?null:t.toInstant(ZoneOffset.UTC);}
    public int read(long account,long id,LocalDateTime now){if(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND NotificationID=?",Integer.class,account,id)==0)return 0;int changed=jdbc.update("UPDATE dbo.Notification SET ReadAt=? WHERE AccountID=? AND NotificationID=? AND ReadAt IS NULL",now,account,id);return changed>0?2:1;}
    public boolean readAll(long account,long through,LocalDateTime now){return jdbc.update("UPDATE dbo.Notification SET ReadAt=? WHERE AccountID=? AND NotificationID<=? AND ReadAt IS NULL",now,account,through)>0;}
    public void readEvent(long account){jdbc.update("INSERT dbo.OutboxEvent(EventType,AggregateType,AggregateReference,Payload,Status,AvailableAt) VALUES('NOTIFICATIONS_READ','Account',?,'{}','PENDING',SYSUTCDATETIME())",Long.toString(account));}
}
