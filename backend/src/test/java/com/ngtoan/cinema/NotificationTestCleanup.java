package com.ngtoan.cinema;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
final class NotificationTestCleanup {
    static void remove(JdbcTemplate jdbc,long... accounts){
        if(accounts.length==0)return;String marks=String.join(",",Collections.nCopies(accounts.length,"?"));Object[] ids=Arrays.stream(accounts).boxed().toArray();
        var args=new ArrayList<Object>();Collections.addAll(args,ids);Collections.addAll(args,ids);Collections.addAll(args,ids);
        jdbc.update("DELETE dbo.AuditRecord WHERE ActorAccountID IN ("+marks+")",ids);
        jdbc.update("DELETE a FROM dbo.AuditRecord a WHERE (a.TargetType='Booking' AND TRY_CONVERT(bigint,a.TargetReference) IN (SELECT BookingID FROM dbo.Booking WHERE AccountID IN ("+marks+"))) OR (a.TargetType='PaymentAttempt' AND TRY_CONVERT(bigint,a.TargetReference) IN (SELECT PaymentAttemptID FROM dbo.PaymentAttempt p JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.AccountID IN ("+marks+"))) OR (a.TargetType='Refund' AND TRY_CONVERT(bigint,a.TargetReference) IN (SELECT RefundID FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.AccountID IN ("+marks+")))",args.toArray());
        var events=jdbc.queryForList("SELECT DISTINCT CONVERT(varchar(36),n.SourceEventID) FROM dbo.Notification n LEFT JOIN dbo.Booking b ON b.BookingID=n.BookingID LEFT JOIN dbo.OutboxEvent e ON e.EventID=n.SourceEventID WHERE n.AccountID IN ("+marks+") OR b.AccountID IN ("+marks+") OR TRY_CONVERT(bigint,JSON_VALUE(e.Payload,'$.actor')) IN ("+marks+")",String.class,args.toArray());
        for(String event:events){jdbc.update("DELETE dbo.Notification WHERE SourceEventID=CONVERT(uniqueidentifier,?)",event);jdbc.update("DELETE dbo.OutboxEvent WHERE EventID=CONVERT(uniqueidentifier,?) AND EventType='NOTIFICATIONS_CHANGED'",event);}
        jdbc.update("DELETE dbo.OutboxEvent WHERE EventType='NOTIFICATIONS_READ' AND TRY_CONVERT(bigint,AggregateReference) IN ("+marks+")",ids);
    }
}
