package com.ngtoan.cinema.infrastructure.persistence;
import com.ngtoan.cinema.application.reporting.ReportStore;import com.ngtoan.cinema.application.movies.Movies;
import java.util.*;import java.math.*;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.stereotype.Repository;

@Repository public class JdbcReportStore implements ReportStore {
    private final JdbcTemplate jdbc;public JdbcReportStore(JdbcTemplate jdbc){this.jdbc=jdbc;}
    // Every source is aggregated independently; never multiply money by seats x food x refunds.
    private static final String CONFIRMED="""
        confirmed AS (SELECT b.* FROM dbo.Booking b JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=b.ConfirmingPaymentAttemptID AND p.BookingID=b.BookingID
          WHERE b.ConfirmedAt IS NOT NULL AND p.SucceededAt IS NOT NULL AND EXISTS(SELECT 1 FROM dbo.BookingSeat bs JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID WHERE bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration))
        """;
    private static final String COHORT=CONFIRMED+"""
        ,
        seats AS (SELECT bs.BookingID,SUM(bs.UnitPriceSnapshot) ticketAmount,COUNT_BIG(*) places,
          SUM(CASE WHEN bs.UnitPriceSnapshot>0 THEN CAST(1 AS bigint) ELSE 0 END) tickets,
          SUM(CASE WHEN bs.UnitPriceSnapshot>0 AND t.Status='VOID' THEN CAST(1 AS bigint) ELSE 0 END) voidTickets
          FROM dbo.BookingSeat bs JOIN confirmed b ON b.BookingID=bs.BookingID AND b.HoldGeneration=bs.HoldGeneration JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID GROUP BY bs.BookingID),
        food AS (SELECT f.BookingID,SUM(f.Quantity*f.UnitPriceSnapshot) foodAmount FROM dbo.BookingFood f JOIN confirmed b ON b.BookingID=f.BookingID GROUP BY f.BookingID)
        """;
    private List<Map<String,Object>> rows(String sql,Object... args){return jdbc.query(sql,(r,i)->{var map=new LinkedHashMap<String,Object>();var meta=r.getMetaData();for(int n=1;n<=meta.getColumnCount();n++){Object v=r.getObject(n);if(v instanceof java.sql.Timestamp time)v=time.toInstant().toString();map.put(meta.getColumnLabel(n),v);}return map;},args);}
    private static Object[] args(List<Object> args){return args.toArray();}
    private static String filters(Range r,List<Object> args,String alias){String sql="";if(r.movie()!=null){sql+=" AND "+alias+".MovieID=?";args.add(r.movie());}if(r.room()!=null){sql+=" AND "+alias+".RoomID=?";args.add(r.room());}return sql;}
    private static String period(Range r) {
        return r.grain().equals("month") ? "CONVERT(char(7),DATEADD(hour,7,at),126)" : "CONVERT(char(10),DATEADD(hour,7,at),126)";
    }
    public List<Map<String,Object>> cash(Range r){String period=period(r);
        return rows("WITH "+COHORT+"""
          ,events AS (
            SELECT p.SucceededAt at,p.Amount collected,CAST(0 AS decimal(18,2)) refunded,
              CASE WHEN b.BookingID IS NOT NULL AND p.Amount=COALESCE(s.ticketAmount,0)+COALESCE(f.foodAmount,0) THEN s.ticketAmount ELSE 0 END ticketSales,
              CASE WHEN b.BookingID IS NOT NULL AND p.Amount=COALESCE(s.ticketAmount,0)+COALESCE(f.foodAmount,0) THEN COALESCE(f.foodAmount,0) ELSE 0 END foodSales,
              CASE WHEN b.BookingID IS NULL OR p.Amount<>COALESCE(s.ticketAmount,0)+COALESCE(f.foodAmount,0) THEN p.Amount ELSE 0 END otherReceipts,
              CAST(0 AS decimal(18,2)) orderRefunds,CAST(0 AS decimal(18,2)) otherRefunds,CAST(1 AS bigint) receipts
            FROM dbo.PaymentAttempt p LEFT JOIN confirmed b ON b.ConfirmingPaymentAttemptID=p.PaymentAttemptID AND b.BookingID=p.BookingID
            LEFT JOIN seats s ON s.BookingID=b.BookingID LEFT JOIN food f ON f.BookingID=b.BookingID
            WHERE p.SucceededAt>=? AND p.SucceededAt<? AND p.SucceededAt<=?
            UNION ALL
            SELECT r.SucceededAt,0,r.Amount,0,0,0,CASE WHEN r.Reason='CUSTOMER_CANCEL' THEN r.Amount ELSE 0 END,CASE WHEN r.Reason<>'CUSTOMER_CANCEL' THEN r.Amount ELSE 0 END,0
            FROM dbo.Refund r WHERE r.Status='SUCCEEDED' AND r.SucceededAt>=? AND r.SucceededAt<? AND r.SucceededAt<=?
          ) SELECT 
          """+period+" period,SUM(collected) collected,SUM(refunded) refunded,SUM(ticketSales) ticketSales,SUM(foodSales) foodSales,SUM(otherReceipts) otherReceipts,SUM(orderRefunds) orderRefunds,SUM(otherRefunds) otherRefunds,SUM(receipts) receipts FROM events GROUP BY "+period+" ORDER BY period",r.start(),r.until(),r.cutoff(),r.start(),r.until(),r.cutoff());
    }

    @Override
    public List<Map<String,Object>> ticketActivity(Range range) {
        var parameters = new ArrayList<Object>(List.of(range.start(), range.until(), range.cutoff()));
        String showFilter = filters(range, parameters, "s");
        String period = period(range);
        // JdbcPaymentStore.cancel writes the same timestamp to Booking and the tickets it changes from VALID to VOID.
        return rows("WITH " + CONFIRMED + """
            , cancelled AS (
              SELECT BookingID,ShowtimeID,HoldGeneration,CancelledAt FROM dbo.Booking
              WHERE Status='CANCELLED' AND ConfirmedAt<=CancelledAt
            ), events AS (
              SELECT ShowtimeID,ConfirmedAt at,'CONFIRMED' kind,0 commercial FROM confirmed
              UNION ALL
              SELECT bs.ShowtimeID,t.IssuedAt,'ISSUED',CASE WHEN bs.UnitPriceSnapshot>0 THEN 1 ELSE 0 END
              FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID
              UNION ALL
              SELECT ShowtimeID,CancelledAt,'CANCELLED',0 FROM cancelled
              UNION ALL
              SELECT b.ShowtimeID,t.VoidedAt,'VOID',CASE WHEN bs.UnitPriceSnapshot>0 THEN 1 ELSE 0 END
              FROM cancelled b JOIN dbo.BookingSeat bs ON bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration
              JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID
              WHERE t.Status='VOID' AND t.VoidedAt=b.CancelledAt AND t.IssuedAt<=t.VoidedAt
            )
            SELECT
            """ + period + """
             period,
              COUNT_BIG(CASE WHEN kind='CONFIRMED' THEN 1 END) confirmedOrders,
              COUNT_BIG(CASE WHEN kind='ISSUED' AND commercial=1 THEN 1 END) issuedTickets,
              COUNT_BIG(CASE WHEN kind='ISSUED' THEN 1 END) issuedPlaces,
              COUNT_BIG(CASE WHEN kind='CANCELLED' THEN 1 END) cancelledOrders,
              COUNT_BIG(CASE WHEN kind='VOID' AND commercial=1 THEN 1 END) voidedTickets,
              COUNT_BIG(CASE WHEN kind='VOID' THEN 1 END) voidedPlaces
            FROM events e JOIN dbo.Showtime s ON s.ShowtimeID=e.ShowtimeID
            WHERE e.at>=? AND e.at<? AND e.at<=?
            """ + showFilter + " GROUP BY " + period + " ORDER BY period", args(parameters));
    }
    public List<Map<String,Object>> movies(Range r){var a=new ArrayList<Object>(List.of(r.start(),r.until(),r.cutoff()));String filter=filters(r,a,"show");var result=rows("WITH "+COHORT+"""
        SELECT TOP(10001) CONVERT(varchar(20),show.MovieID) id,MAX(COALESCE(b.MovieTitleSnapshot,m.Title)) name,
          COUNT(DISTINCT COALESCE(b.MovieTitleSnapshot,m.Title)) nameVariants,SUM(CASE WHEN b.MovieTitleSnapshot IS NULL THEN 1 ELSE 0 END) legacyNames,
          COUNT_BIG(*) orders,SUM(s.tickets) tickets,SUM(s.places) places,SUM(s.ticketAmount) ticketAmount,SUM(s.voidTickets) voidTickets
        FROM confirmed b JOIN seats s ON s.BookingID=b.BookingID JOIN dbo.Showtime show ON show.ShowtimeID=b.ShowtimeID JOIN dbo.Movie m ON m.MovieID=show.MovieID
        WHERE b.ConfirmedAt>=? AND b.ConfirmedAt<? AND b.ConfirmedAt<=?
        """+filter+" GROUP BY show.MovieID ORDER BY SUM(s.ticketAmount) DESC,show.MovieID",args(a));return limited(result);}
    public List<Map<String,Object>> foods(Range r){var a=new ArrayList<Object>(List.of(r.start(),r.until(),r.cutoff()));String filter=filters(r,a,"show");var result=rows("WITH "+COHORT+"""
        SELECT TOP(10001) CONVERT(varchar(20),f.FoodProductID) id,MAX(f.ProductNameSnapshot) name,COUNT(DISTINCT f.ProductNameSnapshot) nameVariants,
          SUM(CAST(f.Quantity AS bigint)) quantity,SUM(f.Quantity*f.UnitPriceSnapshot) amount,
          SUM(CASE WHEN b.Status='CANCELLED' THEN CAST(f.Quantity AS bigint) ELSE 0 END) cancelledQuantity,
          SUM(CASE WHEN b.Status='CANCELLED' THEN f.Quantity*f.UnitPriceSnapshot ELSE 0 END) cancelledAmount
        FROM confirmed b JOIN dbo.BookingFood f ON f.BookingID=b.BookingID JOIN dbo.Showtime show ON show.ShowtimeID=b.ShowtimeID
        WHERE b.ConfirmedAt>=? AND b.ConfirmedAt<? AND b.ConfirmedAt<=?
        """+filter+" GROUP BY f.FoodProductID ORDER BY SUM(f.Quantity*f.UnitPriceSnapshot) DESC,f.FoodProductID",args(a));return limited(result);}
    private static List<Map<String,Object>> limited(List<Map<String,Object>> rows){if(rows.size()>10000)throw new Movies.Failure(422,"report_limit","Vượt 10.000 nhóm; hãy thu hẹp bộ lọc.");return rows;}
    private String showsCte(Range r,List<Object> a){a.add(r.cutoff());a.add(r.cutoff());a.add(r.start());a.add(r.until());String filter=filters(r,a,"s");return """
        WITH sold AS (SELECT b.ShowtimeID,COUNT_BIG(*) sold FROM dbo.Booking b JOIN dbo.BookingSeat bs ON bs.BookingID=b.BookingID AND bs.HoldGeneration=b.HoldGeneration
          JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID AND t.Status='VALID' WHERE b.Status='CONFIRMED' GROUP BY b.ShowtimeID),
        shows AS (SELECT s.ShowtimeID,s.MovieID,s.RoomID,s.StartAt,s.EndAt,s.Status,COALESCE(t.sold,0) sold,
          CASE WHEN s.CapacityRoomID=s.RoomID THEN s.SalesCapacitySnapshot END capacity,
          CASE WHEN s.Status='CANCELLED' THEN 'CANCELLED' WHEN s.EndAt<=? THEN 'ENDED' WHEN s.StartAt<=? THEN 'RUNNING' ELSE 'UPCOMING' END state,
          m.Title movie,room.Name room,s.CapacityGeneration generation
          FROM dbo.Showtime s JOIN dbo.Movie m ON m.MovieID=s.MovieID JOIN dbo.Room room ON room.RoomID=s.RoomID LEFT JOIN sold t ON t.ShowtimeID=s.ShowtimeID
          WHERE s.StartAt>=? AND s.StartAt<?
        """+filter+") ";}
    public Shows shows(Range r,String scope,int page,int size){var a=new ArrayList<Object>();String cte=showsCte(r,a);String where=switch(scope){case "active"->" WHERE state IN ('RUNNING','UPCOMING')";case "history"->" WHERE state IN ('ENDED','CANCELLED')";default->"";};
        var summary=rows(cte+"SELECT COUNT_BIG(*) shows,SUM(CASE WHEN state='CANCELLED' THEN 1 ELSE 0 END) cancelledShows,SUM(CASE WHEN state<>'CANCELLED' AND capacity IS NULL THEN 1 ELSE 0 END) missingCapacity,SUM(CASE WHEN state<>'CANCELLED' AND capacity IS NOT NULL THEN capacity ELSE 0 END) knownCapacity,SUM(CASE WHEN state<>'CANCELLED' AND capacity IS NOT NULL THEN sold ELSE 0 END) knownSold,SUM(CASE WHEN state<>'CANCELLED' THEN sold ELSE 0 END) sold FROM shows",args(a)).getFirst();
        long total=jdbc.queryForObject(cte+"SELECT COUNT_BIG(*) FROM shows"+where,Long.class,args(a));a.add(page*size);a.add(size);
        var items=rows(cte+"SELECT CONVERT(varchar(20),ShowtimeID) id,CONVERT(varchar(20),MovieID) movieId,CONVERT(varchar(20),RoomID) roomId,StartAt startAt,EndAt endAt,movie,room,Status status,state,sold,capacity,generation,CASE WHEN capacity>0 THEN CAST(100.0*sold/capacity AS decimal(8,2)) END occupancy FROM shows"+where+" ORDER BY CASE state WHEN 'RUNNING' THEN 0 WHEN 'UPCOMING' THEN 1 WHEN 'ENDED' THEN 2 ELSE 3 END,StartAt,ShowtimeID OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",args(a));
        Object cap=summary.get("knownCapacity"),sold=summary.get("knownSold");summary.put("occupancy",cap!=null&&new BigDecimal(cap.toString()).signum()>0?new BigDecimal(Objects.toString(sold,"0")).multiply(BigDecimal.valueOf(100)).divide(new BigDecimal(cap.toString()),2,RoundingMode.HALF_UP):null);
        return new Shows(items,total,summary);
    }
    public Map<String,Object> operations(Range r){return rows("WITH "+COHORT+"""
        SELECT
          (SELECT COALESCE(SUM(Amount),0) FROM dbo.PaymentAttempt WHERE SucceededAt>=? AND SucceededAt<? AND SucceededAt<=?) collected,
          (SELECT COUNT_BIG(*) FROM confirmed WHERE ConfirmedAt>=? AND ConfirmedAt<? AND ConfirmedAt<=?) confirmedOrders,
          (SELECT COUNT_BIG(*) FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.UnitPriceSnapshot>0 AND t.IssuedAt>=? AND t.IssuedAt<? AND t.IssuedAt<=?) issuedTickets,
          (SELECT COUNT_BIG(*) FROM dbo.Ticket t WHERE t.IssuedAt>=? AND t.IssuedAt<? AND t.IssuedAt<=?) issuedPlaces,
          (SELECT COUNT_BIG(*) FROM dbo.PaymentAttempt WHERE Status='UNKNOWN') unknownPayments,
          (SELECT COUNT_BIG(*) FROM dbo.Refund WHERE Status='PENDING') pendingRefunds,
          (SELECT COUNT_BIG(*) FROM dbo.Refund WHERE Status='PROCESSING') processingRefunds,
          (SELECT COUNT_BIG(*) FROM dbo.Refund WHERE Status='UNKNOWN') unknownRefunds,
          (SELECT COUNT_BIG(*) FROM dbo.Refund WHERE Status='FAILED') failedRefunds,
          (SELECT COALESCE(SUM(Amount),0) FROM dbo.Refund WHERE Status IN ('PENDING','PROCESSING','UNKNOWN','FAILED')) outstandingAmount
        """,r.start(),r.until(),r.cutoff(),r.start(),r.until(),r.cutoff(),r.start(),r.until(),r.cutoff(),r.start(),r.until(),r.cutoff()).getFirst();}
    public List<Map<String,Object>> latestBookings(Range r){return rows("WITH "+COHORT+"""
        SELECT TOP(5) CONVERT(varchar(20),b.BookingID) id,a.FullName customer,COALESCE(b.MovieTitleSnapshot,m.Title) movie,b.TotalAmount amount,b.ConfirmedAt confirmedAt,b.Status status
        FROM confirmed b JOIN dbo.Account a ON a.AccountID=b.AccountID JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID JOIN dbo.Movie m ON m.MovieID=s.MovieID
        WHERE b.ConfirmedAt<=? ORDER BY b.ConfirmedAt DESC,b.BookingID DESC
        """,r.cutoff());}
    public List<Map<String,Object>> latestReviews(){var result=rows("SELECT TOP(5) CONVERT(varchar(20),r.ReviewID) id,a.FullName customer,a.AvatarUrl avatar,m.Title movie,r.Rating rating,LEFT(r.Comment,220) excerpt,r.CreatedAt createdAt,r.Status status FROM dbo.Review r JOIN dbo.Account a ON a.AccountID=r.AccountID JOIN dbo.Movie m ON m.MovieID=r.MovieID WHERE r.Status<>'DELETED' ORDER BY r.CreatedAt DESC,r.ReviewID DESC");for(var row:result)row.put("avatar",com.ngtoan.cinema.application.auth.GoogleAvatar.safe((String)row.get("avatar")));return result;}
    public Entries entries(Range r,String type,String status,int page,int size){boolean refund=type.equals("refunds");String source=refund?"dbo.Refund":"dbo.PaymentAttempt",id=refund?"RefundID":"PaymentAttemptID";var a=new ArrayList<Object>();String where;
        if(status.isEmpty()){where=" WHERE SucceededAt>=? AND SucceededAt<? AND SucceededAt<=?"+(refund?" AND Status='SUCCEEDED'":"");a.add(r.start());a.add(r.until());a.add(r.cutoff());}else{where=" WHERE Status=?";a.add(status);}
        long total=jdbc.queryForObject("SELECT COUNT_BIG(*) FROM "+source+where,Long.class,args(a));a.add(page*size);a.add(size);return new Entries(rows("SELECT CONVERT(varchar(20),"+id+") id,Amount amount,Status status,SucceededAt succeededAt,CreatedAt createdAt FROM "+source+where+" ORDER BY "+(status.isEmpty()?"SucceededAt":"CreatedAt")+" DESC,"+id+" DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",args(a)),total);}
    public Map<String,Object> options(){return Map.of("movies",rows("SELECT CONVERT(varchar(20),MovieID) id,Title name FROM dbo.Movie ORDER BY Title,MovieID"),"rooms",rows("SELECT CONVERT(varchar(20),RoomID) id,Name name FROM dbo.Room ORDER BY Name,RoomID"));}
}
