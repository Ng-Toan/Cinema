package com.ngtoan.cinema.application.audit;
import com.ngtoan.cinema.application.auth.*;import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.domain.enums.*;
import java.time.*;import java.util.*;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.*;
import org.springframework.security.core.context.SecurityContextHolder;import org.springframework.security.oauth2.jwt.Jwt;
import tools.jackson.databind.ObjectMapper;

@Service public class Audits {
    private final AuditStore store;private final AuthStore auth;private final Clock clock;private final ObjectMapper json;
    public Audits(AuditStore store,AuthStore auth,Clock clock,ObjectMapper json){this.store=store;this.auth=auth;this.clock=clock;this.json=json;}
    public static final Set<String> GROUPS=Set.of("MOVIES","SHOWTIMES","ROOMS","FOODS","NEWS","REVIEWS","ACCOUNTS","TRANSACTIONS","OTHER");
    public static String group(String type){return switch(type){case "Movie"->"MOVIES";case "Showtime"->"SHOWTIMES";case "Room","Seat"->"ROOMS";case "FoodProduct"->"FOODS";case "NewsArticle"->"NEWS";case "Review"->"REVIEWS";case "Account"->"ACCOUNTS";case "Booking","PaymentAttempt","Refund"->"TRANSACTIONS";default->"OTHER";};}
    public static String safe(String value){if(value==null)return null;String s=value.replaceAll("[\\p{Cntrl}]"," ").replaceAll("(?i)[^\\s@]+@[^\\s@]+","[email]").replaceAll("(?<![\\p{L}\\d-])(?:\\+?\\d[ .-]?){9,15}(?![\\p{L}\\d-])","[số điện thoại]");return s.substring(0,Math.min(200,s.length()));}
    public Long requester(){var a=SecurityContextHolder.getContext().getAuthentication();return a!=null&&a.getPrincipal() instanceof Jwt jwt?Long.valueOf(jwt.getSubject()):null;}
    public Map<String,String> snapshot(String type,long id){return store.snapshot(type,id);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void changed(Long actor,String action,String type,long id,Map<String,String> before){
        var after=store.snapshot(type,id);if(before.equals(after))return;
        var changes=new LinkedHashMap<String,Map<String,String>>();var keys=new TreeSet<>(before.keySet());keys.addAll(after.keySet());
        for(String key:keys)if(!Objects.equals(before.get(key),after.get(key))){var pair=new LinkedHashMap<String,String>();
            pair.put("before",value(key,before.get(key)));pair.put("after",value(key,after.get(key)));changes.put(key,pair);}
        write(actor,action,type,id,after.getOrDefault("name",before.get("name")),changes,null);
    }
    private static String value(String key,String value){if(value==null)return null;if(key.startsWith("changed_"))return "Đã thay đổi";return safe(value);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void requested(String action,String type,long id,String reference){write(requester(),action,type,id,store.snapshot(type,id).get("name"),Map.of(),reference);}
    private void write(Long actor,String action,String type,long id,String name,Object changes,String trace){
        store.append(actor,action,type,id,safe(name),group(type),action.endsWith("_REQUESTED")?"REQUESTED":action.endsWith("_UNKNOWN")?"UNKNOWN":action.endsWith("_FAILED")?"FAILED":action.equals("REFUND_PROCESSING")?"PROCESSING":action.equals("REFUND_CREATED")?"PENDING":"SUCCESS",json.writeValueAsString(changes),trace!=null&&trace.matches("[A-Za-z0-9-]{1,100}")?trace:null,LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC));
    }
    private void admin(Movies.Actor actor){if(actor==null)throw new AuthFailure(401);auth.lockFamily(actor.family());var a=auth.account(actor.id(),false);var s=auth.active(actor.family(),actor.id());if(a==null||a.getStatus()!=AccountStatus.ACTIVE||!a.isEmailVerified()||s==null||!s.getExpiresAt().isAfter(LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC)))throw new AuthFailure(401);if(a.getRole()!=AccountRole.ADMIN)throw new Movies.Failure(403,"forbidden","Chỉ Admin được đọc nhật ký.");}
    @Transactional(readOnly=true) public AuditStore.Slice list(Movies.Actor actor,LocalDate from,LocalDate to,String group,String action,String kind,String outcome,String keyword,int page,int size){admin(actor);
        if(page<0||page>1000000||size<1||size>50||keyword.length()>100||!group.isEmpty()&&!GROUPS.contains(group)||!action.matches("[A-Z0-9_]{0,100}")||!Set.of("","ADMIN","CUSTOMER","SYSTEM","UNKNOWN").contains(kind)||!Set.of("","SUCCESS","REQUESTED","UNKNOWN","FAILED","PROCESSING","PENDING").contains(outcome)||from!=null&&(from.getYear()<2||from.getYear()>9998)||to!=null&&(to.getYear()<2||to.getYear()>9998)||from!=null&&to!=null&&(to.isBefore(from)||java.time.temporal.ChronoUnit.DAYS.between(from,to)>366))throw new Movies.Failure(400,"audit_filter","Bộ lọc không hợp lệ; khoảng ngày tối đa 366 ngày, mỗi trang tối đa 50 bản ghi.");
        var zone=ZoneId.of("Asia/Ho_Chi_Minh");return store.list(new AuditStore.Filter(from==null?null:from.atStartOfDay(zone).toInstant(),to==null?null:to.plusDays(1).atStartOfDay(zone).toInstant(),group,action,kind,outcome,keyword.strip(),page,size));}
    @Transactional(readOnly=true) public AuditStore.Row detail(Movies.Actor actor,long id){admin(actor);var row=store.detail(id);if(row==null)throw new Movies.Failure(404,"audit_missing","Không tìm thấy nhật ký.");return row;}
}
