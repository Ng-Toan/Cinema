package com.ngtoan.cinema.application.reviews;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import com.ngtoan.cinema.domain.entity.Review;
import com.ngtoan.cinema.domain.enums.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class Reviews {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;

    public record PublicReview(String id,String author,String avatarUrl,int rating,String comment,Instant createdAt,Instant editedAt) {}
    public record Summary(Double average,long total) {}
    public record Page(List<PublicReview> items,Summary summary,int page,int size) {}
    public record Own(PublicReview review,String status,String moderationReason,Instant moderatedAt,String version) {}
    public record Personal(String eligibility,Instant eligibleAt,Own own) {}
    public record AdminReview(PublicReview review,String movieId,String movieTitle,String status,String moderationReason,String moderator,Instant moderatedAt,String version) {}
    public record AdminPage(List<AdminReview> items,long total,int page,int size) {}
    public record Input(Number rating,String comment,String version) {}
    public record Moderation(String status,String reason,String version) {}
    private final com.ngtoan.cinema.application.notifications.Notifications notifications;private final ReviewStore store;private final AuthStore auth;private final ShowtimeStore schedule;private final Clock clock;private final TransactionTemplate tx;
    public Reviews(ReviewStore store,AuthStore auth,ShowtimeStore schedule,Clock clock,PlatformTransactionManager manager,com.ngtoan.cinema.application.notifications.Notifications notifications){this.store=store;this.notifications=notifications;this.auth=auth;this.schedule=schedule;this.clock=clock;tx=new TransactionTemplate(manager);}
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);}
    private void actor(Movies.Actor actor,boolean admin){
        if(actor==null)throw new AuthFailure(401);
        auth.lockFamily(actor.family());var a=auth.account(actor.id(),false);var session=auth.active(actor.family(),actor.id());
        if(a==null||a.getStatus()!=AccountStatus.ACTIVE||!a.isEmailVerified()||session==null||!session.getExpiresAt().isAfter(now()))throw new AuthFailure(401);
        if(admin&&a.getRole()!=AccountRole.ADMIN)throw error(403,"forbidden","Bạn không có quyền kiểm duyệt đánh giá.");
    }
    private void movie(long id,boolean pub){if(!store.movie(id,pub))throw error(404,"movie_not_found","Không tìm thấy phim.");}
    public Page list(long movie,int page,int size){query(page,size);return tx.execute(t->{store.lock(false);movie(movie,true);return new Page(store.publicPage(movie,page,size),store.summary(movie),page,size);});}
    public Personal personal(Movies.Actor actor,long movie){return tx.execute(t->{actor(actor,false);schedule.lockSchedule();store.lock(false);movie(movie,false);return personalView(actor.id(),movie);});}
    private Personal personalView(long account,long movie){var end=store.eligibleEnd(account,movie);var review=store.active(account,movie);return new Personal(end==null?"NO_ELIGIBLE_TICKET":end.isAfter(now())?"WAITING_FOR_END":"ELIGIBLE",instant(end),review==null?null:own(review));}
    private Own own(Review r){return new Own(store.publicView(r),r.getStatus().name(),r.getModerationReason(),instant(r.getModeratedAt()),Long.toString(r.getVersion()));}
    private void eligible(long account,long movie){var end=store.eligibleEnd(account,movie);if(end==null||end.isAfter(now()))throw error(409,"review_not_eligible","Cần đơn đã thanh toán xác nhận, vé hợp lệ và suất chiếu đã kết thúc để đánh giá.");}
    public Own save(Movies.Actor actor,long movie,Long id,Input input){return tx.execute(t->{
        actor(actor,false);schedule.lockSchedule();store.lock(true);movie(movie,id==null);eligible(actor.id(),movie);
        Review r;if(id==null){if(store.active(actor.id(),movie)!=null)throw error(409,"review_exists","Bạn đã có đánh giá cho phim này. Hãy tải lại để sửa.");r=Review.builder().accountId(actor.id()).movieId(movie).status(ReviewStatus.VISIBLE).build();}
        else{r=owned(actor.id(),movie,id);version(r,input.version());}
        String comment=comment(input.comment());if(input.rating()==null||!Set.of(Byte.class,Short.class,Integer.class,Long.class,java.math.BigInteger.class).contains(input.rating().getClass())||input.rating().doubleValue()<1||input.rating().doubleValue()>5)throw error(400,"review_rating","Chọn số sao nguyên từ 1 đến 5.");
        boolean changed=!Objects.equals(comment,r.getComment())||!Objects.equals(input.rating().shortValue(),r.getRating());
        if(id==null||changed){var auditBefore=id==null?java.util.Map.<String,String>of():audits.snapshot("Review",id);r.setRating(input.rating().shortValue());r.setComment(comment);if(id!=null)r.setEditedAt(now());store.save(r);audits.changed(actor.id(),id==null?"REVIEW_CREATED":"REVIEW_EDITED","Review",r.getReviewId(),auditBefore);notifyReview(r,id==null?"REVIEW_CREATED":"REVIEW_EDITED");}
        return own(r);
    });}
    public void delete(Movies.Actor actor,long movie,long id,String version){tx.executeWithoutResult(t->{actor(actor,false);store.lock(true);var r=owned(actor.id(),movie,id);version(r,version);var auditBefore=audits.snapshot("Review",id);r.setStatus(ReviewStatus.DELETED);store.save(r);audits.changed(actor.id(),"REVIEW_DELETED_BY_AUTHOR","Review",id,auditBefore);notifyReview(r,"REVIEW_DELETED");});}
    public AdminPage admin(Movies.Actor actor,String search,String status,int page,int size){query(page,size);String term=Objects.toString(Movies.text(search,200),"");if(!Set.of("","VISIBLE","HIDDEN").contains(status))throw error(400,"review_query","Trạng thái lọc không hợp lệ.");return tx.execute(t->{actor(actor,true);store.lock(false);return new AdminPage(store.adminPage(term,status,page,size),store.adminCount(term,status),page,size);});}
    public AdminReview detail(Movies.Actor actor,long id){return tx.execute(t->{actor(actor,true);store.lock(false);return store.adminView(required(id));});}
    public AdminReview moderate(Movies.Actor actor,long id,Moderation input){return tx.execute(t->{actor(actor,true);store.lock(true);var r=required(id);version(r,input.version());
        if(!Set.of("VISIBLE","HIDDEN").contains(Objects.toString(input.status(),"")))throw error(400,"review_status","Chỉ được ẩn hoặc hiện lại đánh giá.");
        String reason=Movies.text(input.reason(),500);if(input.status().equals("HIDDEN")&&reason==null)throw error(400,"review_reason","Nhập lý do ẩn đánh giá (tối đa 500 ký tự).");
        boolean notifyHidden="HIDDEN".equals(input.status()) && (r.getStatus()!=ReviewStatus.HIDDEN || !Objects.equals(reason,r.getModerationReason()));
        var auditBefore=audits.snapshot("Review",id);r.setStatus(ReviewStatus.valueOf(input.status()));r.setModerationReason(r.getStatus()==ReviewStatus.HIDDEN?reason:null);r.setModeratedAt(now());r.setModeratedBy(actor.id());store.save(r);audits.changed(actor.id(),"REVIEW_"+input.status(),"Review",id,auditBefore);if(notifyHidden)notifications.hidden(r.getReviewId(),r.getMovieId(),r.getAccountId(),r.getVersion(),actor.id(),store.adminView(r).movieTitle(),reason);return store.adminView(r);
    });}
    private void notifyReview(Review r,String kind){notifications.review(r.getReviewId(),r.getMovieId(),r.getAccountId(),r.getVersion(),kind,store.adminView(r).movieTitle(),r.getRating(),r.getComment());}
    private Review required(long id){var r=store.find(id);if(r==null||r.getStatus()==ReviewStatus.DELETED)throw error(404,"review_not_found","Đánh giá không tồn tại.");return r;}
    private Review owned(long account,long movie,long id){var r=required(id);if(r.getAccountId()!=account||r.getMovieId()!=movie)throw error(404,"review_not_found","Đánh giá không tồn tại.");return r;}
    private static void version(Review r,String version){if(!Long.toString(r.getVersion()).equals(version))throw error(409,"review_changed","Đánh giá đã thay đổi. Tải lại trước khi thao tác.");}
    public static String comment(String text){String normalized=text==null?null:text.replace("\r\n","\n").replace("\r","\n").replaceAll("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$","");String value=Movies.text(normalized,1000);if(value==null||value.length()<10)throw error(400,"review_comment","Nhận xét cần 10–1.000 ký tự sau khi bỏ khoảng trắng đầu/cuối.");return value;}
    private static void query(int page,int size){if(page<0||page>1000000||size<1||size>50)throw error(400,"review_query","Trang không hợp lệ.");}
    public static Instant instant(LocalDateTime time){return time==null?null:time.toInstant(ZoneOffset.UTC);}
    private static Movies.Failure error(int status,String code,String message){return new Movies.Failure(status,code,message);}
}
