package com.ngtoan.cinema.application.reporting;
import java.time.*;import java.util.*;
public interface ReportStore {
    record Range(LocalDate from,LocalDate to,String grain,Long movie,Long room,Instant asOf){
        public LocalDateTime start(){return from.atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();}
        public LocalDateTime until(){return to.plusDays(1).atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();}
        public LocalDateTime cutoff(){return LocalDateTime.ofInstant(asOf,ZoneOffset.UTC);}
    }
    List<Map<String,Object>> cash(Range range);
    List<Map<String,Object>> ticketActivity(Range range);
    List<Map<String,Object>> movies(Range range);
    List<Map<String,Object>> foods(Range range);
    record Shows(List<Map<String,Object>> items,long total,Map<String,Object> summary){}
    Shows shows(Range range,String scope,int page,int size);
    Map<String,Object> operations(Range range);
    List<Map<String,Object>> latestBookings(Range range);
    List<Map<String,Object>> latestReviews();
    record Entries(List<Map<String,Object>> items,long total){}
    Entries entries(Range range,String type,String status,int page,int size);
    Map<String,Object> options();
}
