package com.ngtoan.cinema.application.notifications;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.movies.Movies;
import java.time.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class Notifications {
    public record Item(String id,String kind,String title,String content,String targetType,String targetReference,String category,boolean needsAction,Instant createdAt,Instant readAt) {}
    public record Summary(long unread,String throughId) {}
    public record Page(List<Item> items,long total,long unread,String throughId,int page,int size) {}
    private final NotificationStore store;private final AuthStore auth;private final Clock clock;private final TransactionTemplate tx;
    public Notifications(NotificationStore store,AuthStore auth,Clock clock,PlatformTransactionManager manager){this.store=store;this.auth=auth;this.clock=clock;tx=new TransactionTemplate(manager);}
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);}
    private void actor(Movies.Actor actor){if(actor==null)throw new AuthFailure(401);auth.lockFamily(actor.family());var a=auth.account(actor.id(),false);var s=auth.active(actor.family(),actor.id());if(a==null||a.getStatus()!=com.ngtoan.cinema.domain.enums.AccountStatus.ACTIVE||!a.isEmailVerified()||s==null||!s.getExpiresAt().isAfter(now()))throw new AuthFailure(401);}
    public Page list(Movies.Actor actor,boolean unread,String group,int page,int size){if(!Set.of("ALL","TRANSACTIONS","REVIEWS","ACTION").contains(group)||page<0||page>1000000||size<1||size>50)throw new Movies.Failure(400,"notifications_query","Bộ lọc thông báo không hợp lệ.");return tx.execute(t->{actor(actor);store.lock(false);var s=store.summary(actor.id());return new Page(store.list(actor.id(),unread,group,page,size),store.count(actor.id(),unread,group),s.unread(),s.throughId(),page,size);});}
    public Summary summary(Movies.Actor actor){return tx.execute(t->{actor(actor);store.lock(false);return store.summary(actor.id());});}
    public Summary read(Movies.Actor actor,long id){return tx.execute(t->{actor(actor);store.lock(true);int changed=store.read(actor.id(),id,now());if(changed==0)throw new Movies.Failure(404,"notification_missing","Không tìm thấy thông báo của bạn.");if(changed==2)store.readEvent(actor.id());return store.summary(actor.id());});}
    public Summary readAll(Movies.Actor actor,String through){long id;try{id=Long.parseLong(through);if(id<0)throw new NumberFormatException();}catch(Exception e){throw new Movies.Failure(400,"notifications_boundary","Mốc đánh dấu đã đọc không hợp lệ.");}return tx.execute(t->{actor(actor);store.lock(true);if(store.readAll(actor.id(),id,now()))store.readEvent(actor.id());return store.summary(actor.id());});}
    private void emit(String key,String kind,String title,String content,String type,long reference,String category,boolean action,Long booking,Long owner,boolean admins,Long actor){store.lock(true);store.emit(UUID.nameUUIDFromBytes(("cinema:notifications:"+key).getBytes(StandardCharsets.UTF_8)),kind,shorten(title,160),shorten(content,1800),type,Long.toString(reference),category,action,booking,owner,admins,actor);}
    private static String code(String prefix,long id){return prefix+"-"+String.format(Locale.ROOT,"%03d",id);}
    public static String shorten(String value,int limit){String clean=Objects.toString(value,"").replaceAll("(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}","[email]").replaceAll("\\s+"," ").strip();return clean.length()<=limit?clean:clean.substring(0,limit-1)+"…";}
    private static String money(java.math.BigDecimal amount){return String.format(Locale.forLanguageTag("vi-VN"),"%,.0f đ",amount);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void confirmed(long booking){var c=store.booking(booking);if(c==null||c.tickets()<1)return;String body="Đơn "+code("DON",booking)+" · "+c.tickets()+" vé · "+money(c.amount())+".";
        emit("confirmed:"+booking+":admin","PAYMENT_CONFIRMED","Đơn mới đã thanh toán",body,"Booking",booking,"TRANSACTIONS",false,booking,null,true,c.account());
        emit("confirmed:"+booking+":owner","PAYMENT_CONFIRMED","Thanh toán thành công, vé đã sẵn sàng",body+" Mở chi tiết đơn để xem vé.","Booking",booking,"TRANSACTIONS",false,booking,c.account(),false,c.account());}
    @Transactional(propagation=Propagation.MANDATORY)
    public void cancelled(long booking){var c=store.booking(booking);if(c==null)return;String body="Đơn "+code("DON",booking)+" đã hủy. "+(c.reason()==null?"Khách hủy toàn bộ đơn theo chính sách Cinema.":c.reason());
        emit("cancelled:"+booking+":admin","CANCEL_REQUEST","Khách hủy đơn",body,"Booking",booking,"TRANSACTIONS",false,booking,null,true,c.account());
        emit("cancelled:"+booking+":owner","CANCEL_APPROVED","Yêu cầu hủy được chấp nhận",body+" Yêu cầu hoàn tiền đã được tạo; tiền chưa được xác nhận hoàn thành.","Booking",booking,"TRANSACTIONS",false,booking,c.account(),false,c.account());}
    @Transactional(propagation=Propagation.MANDATORY)
    public void paymentChecking(long payment,long booking,int cycle){emit("payment-check:"+payment+":"+cycle,"PAYMENT_CHECKING","Thanh toán cần đối soát","Giao dịch "+code("TT",payment)+" của đơn "+code("DON",booking)+" chưa có kết quả xác nhận. Cần đối soát.","Payment",payment,"TRANSACTIONS",true,booking,null,true,null);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void cancelRejected(long booking,String reasonCode,String reason){var c=store.booking(booking);if(c==null)return;String text="Đơn "+code("DON",booking)+". "+reason;
        emit("cancel-rejected:"+booking+":"+reasonCode+":owner","CANCEL_REJECTED","Yêu cầu hủy bị từ chối",text,"Booking",booking,"TRANSACTIONS",false,booking,c.account(),false,c.account());
        emit("cancel-rejected:"+booking+":"+reasonCode+":admin","CANCEL_REQUEST","Khách yêu cầu hủy đơn",text+" Hệ thống đã từ chối yêu cầu theo điều kiện hiện hành.","Booking",booking,"TRANSACTIONS",false,booking,null,true,c.account());}
    @Transactional(propagation=Propagation.MANDATORY)
    public void showCancelled(long show){for(var c:store.cancelledShow(show))emit("show-cancelled:"+show+":"+c.booking(),"SHOW_CANCELLED","Suất chiếu đã bị hủy",c.title()+" · Đơn "+code("DON",c.booking())+". "+Objects.toString(c.reason(),"Suất chiếu bị rạp hủy.")+" Xem chi tiết đơn để kiểm tra trạng thái xử lý thực tế.","Booking",c.booking(),"TRANSACTIONS",false,c.booking(),c.account(),false,null);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void refundState(long refund,String state,int attempt){var c=store.refund(refund);if(c==null)return;if(state.equals("SUCCEEDED")){emit("refund-success:"+refund,"REFUND_SUCCEEDED","Hoàn tiền đã được xác nhận","Khoản hoàn "+code("HT",refund)+" · "+money(c.amount())+" của đơn "+code("DON",c.booking())+" đã hoàn thành.","Booking",c.booking(),"TRANSACTIONS",false,c.booking(),c.account(),false,null);}else if(Set.of("UNKNOWN","FAILED").contains(state)){emit("refund-state:"+refund+":"+attempt+":"+state,"REFUND_"+state,state.equals("UNKNOWN")?"Hoàn tiền cần đối soát":"Hoàn tiền chưa thực hiện được","Khoản hoàn "+code("HT",refund)+" · "+money(c.amount())+" của đơn "+code("DON",c.booking())+". "+(state.equals("UNKNOWN")?"Kết quả chưa được xác nhận.":"Lần hoàn tiền đã được xác minh thất bại."),"Refund",refund,"TRANSACTIONS",true,c.booking(),null,true,null);}}
    @Transactional(propagation=Propagation.MANDATORY)
    public void review(long id,long movie,long owner,long version,String kind,String film,int rating,String comment){String verb=kind.equals("REVIEW_CREATED")?"đăng":kind.equals("REVIEW_EDITED")?"sửa":"xóa";emit("review:"+id+":"+version+":"+kind,kind,"Đánh giá "+(verb.equals("đăng")?"mới":verb.equals("sửa")?"đã cập nhật":"đã xóa"),"Khách đã "+verb+" đánh giá cho "+film+" · "+rating+" sao."+(kind.equals("REVIEW_DELETED")?" Đánh giá không còn để kiểm duyệt.":" "+shorten(comment,120)),kind.equals("REVIEW_DELETED")?null:"Review",id,"REVIEWS",false,null,null,true,owner);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void hidden(long review,long movie,long owner,long version,long moderator,String film,String reason){emit("review-hidden:"+review+":"+version,"REVIEW_HIDDEN","Đánh giá của bạn đã bị ẩn",film+". Lý do: "+reason,"Movie",movie,"REVIEWS",false,null,owner,false,moderator);}
}
