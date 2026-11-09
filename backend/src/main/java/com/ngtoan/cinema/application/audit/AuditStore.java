package com.ngtoan.cinema.application.audit;
import java.time.*;import java.util.*;
public interface AuditStore {
    Map<String,String> snapshot(String type,long id);
    void append(Long actor,String action,String type,long id,String name,String group,String outcome,String changes,String trace,LocalDateTime at);
    record Filter(Instant from,Instant until,String group,String action,String actor,String outcome,String keyword,int page,int size) {}
    record Row(String id,Instant occurredAt,String actorId,String actorName,String actorKind,String group,String action,String targetType,String targetReference,String targetName,String outcome,String trace,String changes,boolean legacy,String targetUrl) {}
    record Slice(List<Row> items,long total) {}
    Slice list(Filter filter);Row detail(long id);
}
