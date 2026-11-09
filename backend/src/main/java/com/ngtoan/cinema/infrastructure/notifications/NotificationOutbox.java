package com.ngtoan.cinema.infrastructure.notifications;

import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component @ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
public class NotificationOutbox {
    private final JdbcTemplate jdbc;private final SimpMessagingTemplate messages;
    public NotificationOutbox(JdbcTemplate jdbc,SimpMessagingTemplate messages){this.jdbc=jdbc;this.messages=messages;}
    @Scheduled(fixedDelayString="${cinema.notifications.worker-delay-ms:2000}")
    public void publish(){String lease=UUID.randomUUID().toString();
        jdbc.update("""
            ;WITH jobs AS (SELECT TOP(20) * FROM dbo.OutboxEvent WITH(UPDLOCK,READPAST,READCOMMITTEDLOCK)
              WHERE EventType IN ('NOTIFICATIONS_CHANGED','NOTIFICATIONS_READ') AND AvailableAt<=SYSUTCDATETIME()
              AND (Status='PENDING' OR (Status='PROCESSING' AND LeaseUntil<=SYSUTCDATETIME())) ORDER BY OutboxEventID)
            UPDATE jobs SET Status='PROCESSING',LeaseToken=CONVERT(uniqueidentifier,?),LeaseUntil=DATEADD(second,30,SYSUTCDATETIME()),AttemptCount=AttemptCount+1
            """,lease);
        var events=jdbc.queryForList("SELECT OutboxEventID,CONVERT(varchar(36),EventID) EventID,EventType,AggregateReference,CreatedAt,JSON_VALUE(Payload,'$.actor') Actor FROM dbo.OutboxEvent WHERE EventType IN ('NOTIFICATIONS_CHANGED','NOTIFICATIONS_READ') AND LeaseToken=CONVERT(uniqueidentifier,?) AND Status='PROCESSING'",lease);
        for(var e:events){try{
            boolean read=e.get("EventType").equals("NOTIFICATIONS_READ");var recipients=read?List.of(Map.of("account",e.get("AggregateReference").toString(),"id","0")):jdbc.query("SELECT CONVERT(varchar(20),AccountID),CONVERT(varchar(20),NotificationID) FROM dbo.Notification WHERE SourceEventID=CONVERT(uniqueidentifier,?)",(r,i)->Map.of("account",r.getString(1),"id",r.getString(2)),e.get("EventID"));
            for(var recipient:recipients){var payload=new HashMap<String,Object>();payload.put("eventId",e.get("EventID"));payload.put("type",read?"read":"new");payload.put("self",recipient.get("account").equals(e.get("Actor")));payload.put("notificationId",recipient.get("id"));messages.convertAndSendToUser(recipient.get("account"),"/queue/notifications",payload);}
            jdbc.update("UPDATE dbo.OutboxEvent SET Status='PUBLISHED',PublishedAt=SYSUTCDATETIME(),LeaseUntil=NULL,LeaseToken=NULL WHERE OutboxEventID=? AND LeaseToken=CONVERT(uniqueidentifier,?)",e.get("OutboxEventID"),lease);
        }catch(RuntimeException ignored){
            // Delivery failure cannot roll back business data. Retry after lease; inbox remains queryable.
            jdbc.update("UPDATE dbo.OutboxEvent SET Status='PENDING',AvailableAt=DATEADD(second,10,SYSUTCDATETIME()),LeaseUntil=NULL,LeaseToken=NULL WHERE OutboxEventID=? AND LeaseToken=CONVERT(uniqueidentifier,?)",e.get("OutboxEventID"),lease);
        }}
    }
}
