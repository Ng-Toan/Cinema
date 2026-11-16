package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.payment.RefundStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRefundStore implements RefundStore {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;
    private static final String FROM = """
        FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID
        JOIN dbo.Booking b ON b.BookingID=p.BookingID
        """;
    private static final String SELECT = """
        SELECT TOP (100) r.RefundID,b.BookingID,p.PaymentAttemptID,r.RefundCode,r.Reason,r.Status,
          r.Amount,r.SucceededAt,b.Status,p.Status,p.MerchantReference,
          CASE WHEN r.Status='FAILED' AND p.PayCreateDate IS NOT NULL AND EXISTS (
            SELECT 1 FROM dbo.RefundAttempt a WHERE a.RefundID=r.RefundID AND a.Result='FAILED'
              AND a.RequestReference IS NOT NULL
              AND a.AttemptNumber=(SELECT MAX(x.AttemptNumber) FROM dbo.RefundAttempt x WHERE x.RefundID=r.RefundID)
          ) THEN 1 ELSE 0 END, account.FullName, r.CreatedAt, b.AccountID,
          CASE WHEN r.ProcessingUntil>DATEADD(second,30,r.LastCheckedAt) THEN r.ProcessingUntil
               ELSE DATEADD(second,30,r.LastCheckedAt) END, r.NextCheckAt, r.LastCheckedAt
        """ + FROM + " JOIN dbo.Account account ON account.AccountID=b.AccountID ";
    private final JdbcTemplate jdbc;

    public JdbcRefundStore(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    public List<Refund> list(Long booking,Long account,Long before) {
        var args=new java.util.ArrayList<Long>();
        String sql=SELECT+" WHERE 1=1";
        if (booking!=null) {
            sql+=" AND b.BookingID=?";
            args.add(booking);
        }
        if (account!=null) {
            sql+=" AND b.AccountID=?";
            args.add(account);
        }
        if (before!=null) {
            sql+=" AND r.RefundID<?";
            args.add(before);
        }
        return jdbc.query(sql+" ORDER BY r.RefundID DESC",JdbcRefundStore::map,args.toArray());
    }

    public Refund cancellation(long booking) {
        return jdbc.query(SELECT+" WHERE b.BookingID=? AND r.Reason='CUSTOMER_CANCEL'",
            JdbcRefundStore::map,booking).stream().findFirst().orElse(null);
    }

    public Refund get(long id) {
        return jdbc.query(SELECT+" WHERE r.RefundID=?",JdbcRefundStore::map,id).stream().findFirst().orElse(null);
    }

    public List<History> history(long id) {
        return jdbc.query("""
            SELECT AttemptNumber,Result,RequestedAt,ResponseCode,ProviderReference
            FROM dbo.RefundAttempt WHERE RefundID=? ORDER BY AttemptNumber DESC
            """,(rs,i)->new History(rs.getInt(1),rs.getString(2),instant(rs,3),rs.getString(4),rs.getString(5)),id);
    }

    @Override
    public boolean confirmManually(long id, LocalDateTime now) {
        return jdbc.update("""
            UPDATE r SET Status='SUCCEEDED',SucceededAt=?,NextCheckAt=NULL,ProcessingUntil=NULL
            FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID
            WHERE r.RefundID=? AND r.Status IN ('PENDING','PROCESSING','UNKNOWN','FAILED')
              AND (r.ProcessingUntil IS NULL OR r.ProcessingUntil<=?)
              AND p.Status='SUCCEEDED' AND p.SucceededAt IS NOT NULL
              AND r.Amount=p.Amount AND r.Currency=p.Currency
            """, now, id, now) == 1;
    }

    public List<Long> due(LocalDateTime now) {
        return jdbc.queryForList("""
            SELECT TOP(10) RefundID FROM dbo.Refund
            WHERE Status IN ('PENDING','UNKNOWN','PROCESSING') AND (NextCheckAt IS NULL OR NextCheckAt<=?)
              AND (Status='PENDING' OR AutoQueryCount<12)
              AND (ProcessingUntil IS NULL OR ProcessingUntil<=?)
            ORDER BY NextCheckAt,RefundID
            """,Long.class,now,now);
    }

    public Work claim(long id,String action,LocalDateTime now) {
        var refund=get(id);
        var auditBefore=audits.snapshot("Refund",id);
        if (refund==null) return null;
        boolean send="retry".equals(action) && refund.canRetry()
            || "auto".equals(action) && "PENDING".equals(refund.status());
        boolean check=List.of("auto","reconcile").contains(action)
            && List.of("PROCESSING","UNKNOWN").contains(refund.status());
        if (!send && !check) return null;

        var work=jdbc.query("""
            SELECT COALESCE(a.AttemptNumber,0),p.MerchantReference,r.Amount,p.ProviderReference,p.CreatedAt,a.ProviderReference,a.RequestReference,
                   p.PayTxnRef,p.PayCreateDate,p.PayTmnCode
            """+FROM+"""
            OUTER APPLY (SELECT TOP(1) AttemptNumber,ProviderReference,RequestReference FROM dbo.RefundAttempt
                         WHERE RefundID=r.RefundID ORDER BY AttemptNumber DESC) a
            WHERE r.RefundID=? AND p.Status='SUCCEEDED' AND p.Provider='VNPAY'
              AND r.Amount=p.Amount AND p.ProviderReference IS NOT NULL
              AND (r.ProcessingUntil IS NULL OR r.ProcessingUntil<=?)
              AND (?='reconcile' OR r.NextCheckAt IS NULL OR r.NextCheckAt<=? OR r.Status='FAILED')
              AND (?<>'reconcile' OR r.LastCheckedAt IS NULL OR r.LastCheckedAt<=?)
              AND (?<>'auto' OR r.Status='PENDING' OR r.AutoQueryCount<12)
            """,(rs,i)->new Work(id,rs.getInt(1)+(send?1:0),send?UUID.randomUUID().toString().replace("-",""):null,
                rs.getString(8)!=null?rs.getString(8):rs.getString(2).replace("-","").toLowerCase(java.util.Locale.ROOT),rs.getBigDecimal(3),rs.getString(4),
                rs.getObject(5,LocalDateTime.class),rs.getString(6),rs.getString(7),now.plusMinutes(1),rs.getString(9),rs.getString(10)),
                id,now,action,now,action,now.minusSeconds(30),action).stream().findFirst().orElse(null);
        if (work==null || work.number()==0) return null;
        if (send) {
            jdbc.update("""
                INSERT dbo.RefundAttempt(RefundID,AttemptNumber,Result,RequestedAt,RequestReference)
                VALUES (?,?,'PENDING',?,?)
                """,id,work.number(),now,work.request());
        } else {
            jdbc.update("UPDATE dbo.RefundAttempt SET Result='UNKNOWN' WHERE RefundID=? AND AttemptNumber=? AND Result='PENDING'",
                id,work.number());
        }
        jdbc.update("UPDATE dbo.Refund SET Status=?,NextCheckAt=?,ProcessingUntil=?,LastCheckedAt=?,AutoQueryCount=CASE WHEN ?=1 THEN 0 ELSE AutoQueryCount+? END WHERE RefundID=?",
            send?"PROCESSING":"UNKNOWN",work.leaseUntil(),work.leaseUntil(),now,send?1:0,!send && "auto".equals(action)?1:0,id);
        audits.changed(null,send?"REFUND_PROCESSING":"REFUND_UNKNOWN","Refund",id,auditBefore);
        return work;
    }

    public void complete(Work work,Result result,LocalDateTime now) {
        var auditBefore=audits.snapshot("Refund",work.id());
        int updated=jdbc.update("""
            UPDATE a SET Result=?,ResponseCode=COALESCE(?,a.ResponseCode),ProviderReference=CASE WHEN ?='UNKNOWN' THEN COALESCE(a.ProviderReference,?) ELSE COALESCE(?,a.ProviderReference) END
            FROM dbo.RefundAttempt a JOIN dbo.Refund r ON r.RefundID=a.RefundID
            WHERE a.RefundID=? AND a.AttemptNumber=? AND a.Result IN ('PENDING','UNKNOWN')
              AND r.Status IN ('PROCESSING','UNKNOWN')
              AND r.ProcessingUntil=?
              AND NOT EXISTS (SELECT 1 FROM dbo.RefundAttempt n WHERE n.RefundID=a.RefundID AND n.AttemptNumber>a.AttemptNumber)
            """,result.status(),result.code(),result.status(),result.providerReference(),result.providerReference(),work.id(),work.number(),work.leaseUntil());
        if (updated==1) {
            jdbc.update("UPDATE dbo.Refund SET Status=?,SucceededAt=?,NextCheckAt=CASE WHEN AutoQueryCount>=12 THEN NULL ELSE ? END,ProcessingUntil=NULL WHERE RefundID=?",
                result.status(),"SUCCEEDED".equals(result.status())?now:null,
                "UNKNOWN".equals(result.status())?now.plusMinutes(5):null,work.id());
        }
        audits.changed(null,"REFUND_"+result.status(),"Refund",work.id(),auditBefore);
    }

    private static Refund map(ResultSet rs,int row) throws SQLException {
        return new Refund(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),
            rs.getString(6),rs.getBigDecimal(7),instant(rs,8),rs.getString(9),rs.getString(10),rs.getString(11),rs.getBoolean(12),rs.getString(13),instant(rs,14),rs.getString(15),instant(rs,16),instant(rs,17),instant(rs,18));
    }

    private static Instant instant(ResultSet rs,int column) throws SQLException {
        var time=rs.getObject(column,LocalDateTime.class);
        return time==null?null:time.toInstant(ZoneOffset.UTC);
    }
}
