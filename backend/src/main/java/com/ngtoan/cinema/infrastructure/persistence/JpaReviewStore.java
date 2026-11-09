package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.reviews.*;
import com.ngtoan.cinema.application.auth.GoogleAvatar;
import com.ngtoan.cinema.domain.entity.*;
import jakarta.persistence.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class JpaReviewStore implements ReviewStore {
    @PersistenceContext private EntityManager em;
    public void lock(boolean write){
        em.createNativeQuery("SELECT TOP (1) ReviewID FROM dbo.Review").getResultList();
        em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource='Cinema.Reviews',@LockMode=:mode,@LockOwner='Transaction',@LockTimeout=10000; IF @r<0 THROW 51018,'Reviews busy',1;").setParameter("mode",write?"Exclusive":"Shared").executeUpdate();
    }
    public boolean movie(long id,boolean pub){return em.createQuery("select count(m) from Movie m where m.movieId=:id"+(pub?" and m.status=com.ngtoan.cinema.domain.enums.MovieStatus.PUBLISHED":""),Long.class).setParameter("id",id).getSingleResult()>0;}
    public LocalDateTime eligibleEnd(long account,long movie){
        var result=em.createNativeQuery("""
            SELECT MIN(s.EndAt) FROM dbo.Booking b JOIN dbo.Showtime s ON s.ShowtimeID=b.ShowtimeID
            JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=b.ConfirmingPaymentAttemptID AND p.BookingID=b.BookingID
            WHERE b.AccountID=:account AND s.MovieID=:movie AND b.Status='CONFIRMED' AND b.ConfirmedAt IS NOT NULL
             AND p.Status='SUCCEEDED' AND s.Status<>'CANCELLED'
             AND EXISTS(SELECT 1 FROM dbo.BookingSeat bs JOIN dbo.Ticket t ON t.BookingSeatID=bs.BookingSeatID
                WHERE bs.BookingID=b.BookingID AND t.Status='VALID')
            """).setParameter("account",account).setParameter("movie",movie).getSingleResult();
        return result==null?null:result instanceof LocalDateTime d?d:((java.sql.Timestamp)result).toLocalDateTime();
    }
    public Review active(long account,long movie){return em.createQuery("select r from Review r where r.accountId=:account and r.movieId=:movie and r.status<>com.ngtoan.cinema.domain.enums.ReviewStatus.DELETED",Review.class).setParameter("account",account).setParameter("movie",movie).getResultList().stream().findFirst().orElse(null);}
    public Review find(long id){return em.find(Review.class,id);}
    public Reviews.Summary summary(long movie){var r=em.createQuery("select avg(cast(r.rating as double)),count(r) from Review r where r.movieId=:movie and r.status=com.ngtoan.cinema.domain.enums.ReviewStatus.VISIBLE",Object[].class).setParameter("movie",movie).getSingleResult();long total=(Long)r[1];return new Reviews.Summary(total==0?null:java.math.BigDecimal.valueOf(((Number)r[0]).doubleValue()).setScale(1,java.math.RoundingMode.HALF_UP).doubleValue(),total);}
    private static final String PUBLIC="r.reviewId,a.fullName,a.avatarUrl,r.rating,r.comment,r.createdAt,r.editedAt";
    private Reviews.PublicReview publicRow(Object[] r){return new Reviews.PublicReview(r[0].toString(),(String)r[1],GoogleAvatar.safe((String)r[2]),((Number)r[3]).intValue(),(String)r[4],Reviews.instant((LocalDateTime)r[5]),Reviews.instant((LocalDateTime)r[6]));}
    public List<Reviews.PublicReview> publicPage(long movie,int page,int size){return em.createQuery("select "+PUBLIC+" from Review r join Account a on a.accountId=r.accountId where r.movieId=:movie and r.status=com.ngtoan.cinema.domain.enums.ReviewStatus.VISIBLE order by r.createdAt desc,r.reviewId desc",Object[].class).setParameter("movie",movie).setFirstResult(page*size).setMaxResults(size).getResultList().stream().map(this::publicRow).toList();}
    public Reviews.PublicReview publicView(Review r){return publicRow(em.createQuery("select "+PUBLIC+" from Review r join Account a on a.accountId=r.accountId where r.reviewId=:id",Object[].class).setParameter("id",r.getReviewId()).getSingleResult());}
    private static final String ADMIN=PUBLIC+",r.movieId,m.title,r.status,r.moderationReason,moderator.fullName,r.moderatedAt,r.version";
    private static final String JOINS=" from Review r join Account a on a.accountId=r.accountId join Movie m on m.movieId=r.movieId left join Account moderator on moderator.accountId=r.moderatedBy";
    private String where(String search,String status){return " where r.status<>com.ngtoan.cinema.domain.enums.ReviewStatus.DELETED"+(status.isEmpty()?"":" and r.status=:status")+(search.isEmpty()?"":" and (a.fullName like :search escape '!' or m.title like :search escape '!')");}
    private <T> TypedQuery<T> bind(TypedQuery<T> q,String search,String status){if(!status.isEmpty())q.setParameter("status",com.ngtoan.cinema.domain.enums.ReviewStatus.valueOf(status));if(!search.isEmpty())q.setParameter("search","%"+search.replace("!","!!").replace("%","!%").replace("_","!_").replace("[","![")+"%");return q;}
    private Reviews.AdminReview adminRow(Object[] r){return new Reviews.AdminReview(publicRow(r),r[7].toString(),(String)r[8],r[9].toString(),(String)r[10],(String)r[11],Reviews.instant((LocalDateTime)r[12]),r[13].toString());}
    public List<Reviews.AdminReview> adminPage(String search,String status,int page,int size){return bind(em.createQuery("select "+ADMIN+JOINS+where(search,status)+" order by r.createdAt desc,r.reviewId desc",Object[].class),search,status).setFirstResult(page*size).setMaxResults(size).getResultList().stream().map(this::adminRow).toList();}
    public long adminCount(String search,String status){return bind(em.createQuery("select count(r)"+JOINS+where(search,status),Long.class),search,status).getSingleResult();}
    public Reviews.AdminReview adminView(Review review){return adminRow(em.createQuery("select "+ADMIN+JOINS+" where r.reviewId=:id",Object[].class).setParameter("id",review.getReviewId()).getSingleResult());}
    public void save(Review review){if(review.getReviewId()==null)em.persist(review);em.flush();em.refresh(review);}
    public void audit(long actor,Review review,String action,LocalDateTime now){em.persist(AuditRecord.builder().actorAccountId(actor).action(action).targetType("Review").targetReference(review.getReviewId().toString()).occurredAt(now).build());em.flush();}
}
