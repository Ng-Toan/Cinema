package com.ngtoan.cinema.infrastructure.persistence;
import com.ngtoan.cinema.application.audit.*;
import java.time.*;import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.stereotype.Repository;

@Repository public class JdbcAuditStore implements AuditStore {
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    private final JdbcTemplate jdbc;public JdbcAuditStore(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public Map<String,String> snapshot(String type,long id){
        em.flush();
        String query=switch(type){
            case "Movie"->"SELECT Title name,Status status,DurationMinutes duration,ReleaseDate releaseDate,AgeRating ageRating,Director director,Country country,Language language,Description changed_content,PosterUrl changed_image,BackdropUrl changed_backdrop,TrailerVideoId changed_trailer,(SELECT STRING_AGG(CONVERT(varchar(20),GenreID),',') WITHIN GROUP(ORDER BY GenreID) FROM dbo.MovieGenre WHERE MovieID=m.MovieID) genres FROM dbo.Movie m WHERE MovieID=?";
            case "NewsArticle"->"SELECT Title name,Status status,Slug slug,Category category,IsFeatured featured,Content changed_content,Summary changed_summary,ImageUrl changed_image FROM dbo.NewsArticle WHERE NewsArticleID=?";
            case "Review"->"SELECT CONCAT(N'Đánh giá #',ReviewID) name,Status status,Rating rating,Comment changed_content,ModerationReason changed_reason FROM dbo.Review WHERE ReviewID=?";
            case "Showtime"->"SELECT CONCAT(N'Suất #',ShowtimeID) name,Status status,MovieID movieId,RoomID roomId,StartAt startAt,EndAt endAt,CancellationReason changed_reason FROM dbo.Showtime WHERE ShowtimeID=?";
            case "Room"->"SELECT Name name,Status status FROM dbo.Room WHERE RoomID=?";
            case "Seat"->"SELECT SeatCode name,Status status,RoomID roomId FROM dbo.Seat WHERE SeatID=?";
            case "FoodProduct"->"SELECT Name name,Status status,CurrentPrice amount,Category category,Description changed_content,ImageUrl changed_image FROM dbo.FoodProduct WHERE FoodProductID=?";
            case "Account"->"SELECT FullName name,Status status,Role role FROM dbo.Account WHERE AccountID=?";
            case "Booking"->"SELECT CONCAT('DON-',RIGHT('000'+CONVERT(varchar(20),BookingID),CASE WHEN LEN(CONVERT(varchar(20),BookingID))>3 THEN LEN(CONVERT(varchar(20),BookingID)) ELSE 3 END)) name,Status status,TotalAmount amount,(SELECT COUNT(*) FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration AND t.Status='VALID') tickets FROM dbo.Booking b WHERE BookingID=?";
            case "PaymentAttempt"->"SELECT CONCAT('TT-',PaymentAttemptID) name,Status status,Amount amount,BookingID bookingId FROM dbo.PaymentAttempt WHERE PaymentAttemptID=?";
            case "Refund"->"SELECT CONCAT('HT-',RefundID) name,Status status,Amount amount,PaymentAttemptID paymentId,Reason reasonCode FROM dbo.Refund WHERE RefundID=?";
            default->throw new IllegalArgumentException("Unsupported audit target");};
        var rows=jdbc.queryForList(query,id);if(rows.isEmpty())return Map.of();var result=new LinkedHashMap<String,String>();rows.getFirst().forEach((k,v)->result.put(k,v==null?null:v.toString()));return result;
    }
    public void append(Long actor,String action,String type,long id,String name,String group,String outcome,String changes,String trace,LocalDateTime at){
        // Snapshot actor now, never reconstruct old identity from a renamed account.
        var who=actor==null?List.<Map<String,Object>>of():jdbc.queryForList("SELECT FullName,Role FROM dbo.Account WHERE AccountID=?",actor);
        String actorName=actor==null?"Hệ thống":who.isEmpty()?"Tài khoản #"+actor:Audits.safe((String)who.getFirst().get("FullName"));
        String kind=actor==null?"SYSTEM":who.isEmpty()?"UNKNOWN":who.getFirst().get("Role").toString();
        jdbc.update("INSERT dbo.AuditRecord(ActorAccountID,Action,TargetType,TargetReference,OccurredAt,ActorNameSnapshot,ActorKind,TargetNameSnapshot,FunctionGroup,Outcome,Changes,TraceCode) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",actor,action,type,Long.toString(id),at,actorName,kind,name,group,outcome,changes,trace);
    }
    private static final String BASE="FROM dbo.AuditRecord r ";
    private static final String GROUP="COALESCE(r.FunctionGroup,CASE r.TargetType WHEN 'Movie' THEN 'MOVIES' WHEN 'Showtime' THEN 'SHOWTIMES' WHEN 'Room' THEN 'ROOMS' WHEN 'Seat' THEN 'ROOMS' WHEN 'FoodProduct' THEN 'FOODS' WHEN 'NewsArticle' THEN 'NEWS' WHEN 'Review' THEN 'REVIEWS' WHEN 'Account' THEN 'ACCOUNTS' WHEN 'Booking' THEN 'TRANSACTIONS' WHEN 'PaymentAttempt' THEN 'TRANSACTIONS' WHEN 'Refund' THEN 'TRANSACTIONS' ELSE 'OTHER' END)";
    private static final String KIND="COALESCE(r.ActorKind,CASE WHEN r.ActorAccountID IS NULL THEN 'SYSTEM' ELSE 'UNKNOWN' END)";
    private static final String OUTCOME="COALESCE(r.Outcome,'UNKNOWN')";
    private static final String FIELDS="SELECT r.AuditRecordID,r.OccurredAt,r.ActorAccountID,r.ActorNameSnapshot,"+KIND+" ActorKind,"+GROUP+" FunctionGroup,r.Action,r.TargetType,r.TargetReference,r.TargetNameSnapshot,"+OUTCOME+" Outcome,r.TraceCode,r.Changes,r.FunctionGroup Legacy ";
    private Row row(java.sql.ResultSet r,int i)throws java.sql.SQLException {
        String type=r.getString("TargetType"),ref=r.getString("TargetReference");
        return new Row(r.getString("AuditRecordID"),r.getObject("OccurredAt",LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getString("ActorAccountID"),Optional.ofNullable(Audits.safe(r.getString("ActorNameSnapshot"))).orElse(r.getString("ActorAccountID")==null?"Hệ thống":"Tài khoản #"+r.getString("ActorAccountID")),r.getString("ActorKind"),r.getString("FunctionGroup"),r.getString("Action"),type,ref!=null&&ref.matches("[0-9]{1,19}")?ref:Audits.safe(ref),Audits.safe(r.getString("TargetNameSnapshot")),r.getString("Outcome"),safeTrace(r.getString("TraceCode")),r.getString("Changes"),r.getString("Legacy")==null,null);
    }
    private static String safeTrace(String value){return value!=null&&value.matches("[A-Za-z0-9-]{1,100}")?value:null;}
    public Slice list(Filter f){var args=new ArrayList<Object>();String where=" WHERE 1=1";
        if(f.from()!=null){where+=" AND r.OccurredAt>=?";args.add(LocalDateTime.ofInstant(f.from(),ZoneOffset.UTC));}if(f.until()!=null){where+=" AND r.OccurredAt<?";args.add(LocalDateTime.ofInstant(f.until(),ZoneOffset.UTC));}
        if(!f.group().isEmpty()){where+=" AND "+GROUP+"=?";args.add(f.group());}if(!f.action().isEmpty()){where+=" AND r.Action=?";args.add(f.action());}if(!f.actor().isEmpty()){where+=" AND "+KIND+"=?";args.add(f.actor());}if(!f.outcome().isEmpty()){where+=" AND "+OUTCOME+"=?";args.add(f.outcome());}
        if(!f.keyword().isEmpty()){where+=" AND (r.ActorNameSnapshot LIKE ? ESCAPE '!' OR r.TargetReference LIKE ? ESCAPE '!' OR r.TargetNameSnapshot LIKE ? ESCAPE '!' OR CONVERT(varchar(20),r.ActorAccountID)=?)";String word="%"+f.keyword().replace("!","!!").replace("%","!%").replace("_","!_").replace("[","![")+"%";args.add(word);args.add(word);args.add(word);args.add(f.keyword());}
        Long total=jdbc.queryForObject("SELECT COUNT_BIG(*) "+BASE+where,Long.class,args.toArray());args.add(f.page()*f.size());args.add(f.size());
        return new Slice(jdbc.query(FIELDS+BASE+where+" ORDER BY r.OccurredAt DESC,r.AuditRecordID DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",this::row,args.toArray()),total);
    }
    public Row detail(long id){var rows=jdbc.query(FIELDS+BASE+" WHERE r.AuditRecordID=?",this::row,id);if(rows.isEmpty())return null;var r=rows.getFirst();String path=path(r.targetType(),r.targetReference());return new Row(r.id(),r.occurredAt(),r.actorId(),r.actorName(),r.actorKind(),r.group(),r.action(),r.targetType(),r.targetReference(),r.targetName(),r.outcome(),r.trace(),r.changes(),r.legacy(),path);}
    private String path(String type,String ref){if(ref==null||!ref.matches("[1-9][0-9]{0,18}"))return null;
        String table=switch(type){case "Booking","PaymentAttempt","Refund","Review","NewsArticle","Movie","Account"->type;default->null;};if(table==null)return null;
        if(jdbc.queryForObject("SELECT COUNT(*) FROM dbo."+table+" WHERE "+table+"ID=?"+(type.equals("Review")?" AND Status<>'DELETED'":""),Integer.class,Long.valueOf(ref))==0)return null;
        return switch(type){case "Booking"->"/admin/bookings?id="+ref;case "PaymentAttempt"->"/admin/payments?id="+ref;case "Refund"->"/admin/refunds?id="+ref;case "Review"->"/admin/reviews?id="+ref;default->null;};
    }
}
