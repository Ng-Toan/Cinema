package com.ngtoan.cinema.infrastructure.payment;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
public class PaymentSeatOutbox {
    private record Event(long id,String showtime) {}
    private final JdbcTemplate jdbc;
    private final SimpMessagingTemplate messages;
    public PaymentSeatOutbox(JdbcTemplate jdbc,SimpMessagingTemplate messages) { this.jdbc=jdbc; this.messages=messages; }

    @Scheduled(fixedDelay=2000)
    public void publish() {
        String lease=UUID.randomUUID().toString();
        jdbc.update("""
            ;WITH next_events AS (
              SELECT TOP(20) * FROM dbo.OutboxEvent WITH (UPDLOCK,READPAST,READCOMMITTEDLOCK)
              WHERE EventType='PAYMENT_SEATS_SOLD' AND AvailableAt<=SYSUTCDATETIME()
                AND (Status='PENDING' OR (Status='PROCESSING' AND LeaseUntil<=SYSUTCDATETIME()))
              ORDER BY OutboxEventID
            )
            UPDATE next_events SET Status='PROCESSING',LeaseToken=CONVERT(uniqueidentifier,?),
              LeaseUntil=DATEADD(second,30,SYSUTCDATETIME()),AttemptCount=AttemptCount+1
            """,lease);
        var events=jdbc.query("""
            SELECT OutboxEventID,AggregateReference FROM dbo.OutboxEvent
            WHERE Status='PROCESSING' AND LeaseToken=CONVERT(uniqueidentifier,?)
            """,(rs,i)->new Event(rs.getLong(1),rs.getString(2)),lease);
        for (var event:events) {
            try { messages.convertAndSend("/topic/seats/"+event.showtime(),"refresh"); }
            catch (org.springframework.messaging.MessagingException ignored) { continue; }
            jdbc.update("""
                UPDATE dbo.OutboxEvent SET Status='PUBLISHED',PublishedAt=SYSUTCDATETIME(),LeaseToken=NULL,LeaseUntil=NULL
                WHERE OutboxEventID=? AND LeaseToken=CONVERT(uniqueidentifier,?)
                """,event.id(),lease);
        }
    }
}
