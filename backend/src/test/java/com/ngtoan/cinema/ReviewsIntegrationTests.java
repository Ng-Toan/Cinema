package com.ngtoan.cinema;

import com.ngtoan.cinema.application.reviews.*;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.auth.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class ReviewsIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired Reviews reviews;@Autowired JdbcTemplate jdbc;@Autowired AuthService auth;@Autowired PasswordEncoder passwords;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;@Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    @Autowired MutableClock clock;
    @Autowired com.ngtoan.cinema.application.notifications.Notifications notifications;
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @org.springframework.test.context.DynamicPropertySource static void browserConfig(org.springframework.test.context.DynamicPropertyRegistry r){r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4272");r.add("cinema.auth.local-http",()->"true");r.add("cinema.auth.cookie-secure",()->"false");}
    long movie,show,room,customer,second,admin;Movies.Actor one,two,moderator;AuthService.Session firstSession;String prefix;
    static class MutableClock extends Clock {volatile Instant current=Instant.now();public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return current;}}
    @org.springframework.boot.test.context.TestConfiguration static class Time { @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary MutableClock reviewClock(){return new MutableClock();} }
    @BeforeEach void setup(){
        clock.current=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);prefix="review-"+UUID.randomUUID();
        customer=account("CUSTOMER");second=account("CUSTOMER");admin=account("ADMIN");
        firstSession=login(customer);one=new Movies.Actor(customer,firstSession.family);two=new Movies.Actor(second,login(second).family);moderator=new Movies.Actor(admin,login(admin).family);
        movie=jdbc.queryForObject("INSERT dbo.Movie(Title,Description,DurationMinutes,AgeRating,Status,ReleaseDate) OUTPUT inserted.MovieID VALUES(?,N'Một câu chuyện điện ảnh để kiểm thử đánh giá.',90,'P','PUBLISHED',?)",Long.class,prefix,LocalDate.now(ZoneOffset.UTC));
        room=jdbc.queryForObject("SELECT RoomID FROM dbo.Room WHERE Name=N'Phòng 07'",Long.class);
        show=jdbc.queryForObject("INSERT dbo.Showtime(MovieID,RoomID,StartAt,EndAt,CleanupMinutes,Status) OUTPUT inserted.ShowtimeID VALUES(?,?,?,?,15,'CLOSED')",Long.class,movie,room,utc(clock.current.minusSeconds(5400)),utc(clock.current));
    }
    long account(String role){String email=UUID.randomUUID()+"@example.test";return jdbc.queryForObject("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) OUTPUT inserted.AccountID VALUES(?,?,?,?, 'ACTIVE',?,1)",Long.class,"Khán giả test",email,email.toUpperCase(Locale.ROOT),role,passwords.encode("Review fixture 12345"));}
    AuthService.Session login(long id){return auth.login(jdbc.queryForObject("SELECT Email FROM dbo.Account WHERE AccountID=?",String.class,id),"Review fixture 12345",prefix);}
    static LocalDateTime utc(Instant at){return LocalDateTime.ofInstant(at,ZoneOffset.UTC);}
    long ticket(long account){
        long booking=jdbc.queryForObject("INSERT dbo.Booking(AccountID,ShowtimeID,TotalAmount,Currency,Status,ConfirmedAt,HoldExpiresAt,HoldGeneration) OUTPUT inserted.BookingID VALUES(?,?,100000,'VND','CONFIRMED',?,?,1)",Long.class,account,show,utc(clock.current.minusSeconds(6000)),utc(clock.current.plusSeconds(60)));
        long payment=jdbc.queryForObject("INSERT dbo.PaymentAttempt(BookingID,Provider,MerchantReference,Amount,Currency,Status,SucceededAt) OUTPUT inserted.PaymentAttemptID VALUES(?,'VNPAY',?,100000,'VND','SUCCEEDED',?)",Long.class,booking,UUID.randomUUID().toString(),utc(clock.current.minusSeconds(6000)));
        jdbc.update("UPDATE dbo.Booking SET ConfirmingPaymentAttemptID=? WHERE BookingID=?",payment,booking);
        long seat=jdbc.queryForObject("SELECT TOP (1) SeatID FROM dbo.Seat s WHERE RoomID=? AND NOT EXISTS(SELECT 1 FROM dbo.ShowtimeSeat ss WHERE ss.SeatID=s.SeatID AND ss.ShowtimeID="+show+") ORDER BY SeatID",Long.class,room);
        var seats=jdbc.queryForList("SELECT ShowtimeSeatID FROM dbo.ShowtimeSeat WHERE ShowtimeID=? AND SeatID=?",Long.class,show,seat);
        long ss=seats.isEmpty()?jdbc.queryForObject("INSERT dbo.ShowtimeSeat(ShowtimeID,SeatID,RoomID,SeatTypeID,SeatCodeSnapshot,Status) OUTPUT inserted.ShowtimeSeatID SELECT ?,SeatID,RoomID,SeatTypeID,SeatCode,'AVAILABLE' FROM dbo.Seat WHERE SeatID=?",Long.class,show,seat):seats.getFirst();
        long bs=jdbc.queryForObject("INSERT dbo.BookingSeat(BookingID,ShowtimeID,ShowtimeSeatID,SeatCodeSnapshot,SeatTypeNameSnapshot,UnitPriceSnapshot,HoldGeneration) OUTPUT inserted.BookingSeatID VALUES(?,?,?,N'A1',N'Thường',100000,1)",Long.class,booking,show,ss);
        jdbc.update("UPDATE dbo.ShowtimeSeat SET Status='SOLD',CurrentBookingSeatID=? WHERE ShowtimeSeatID=?",bs,ss);
        jdbc.update("INSERT dbo.Ticket(BookingSeatID,TicketCode,Status,IssuedAt) VALUES(?,NEWID(),'VALID',?)",bs,utc(clock.current.minusSeconds(6000)));return booking;
    }
    @AfterEach void cleanup(){
        NotificationTestCleanup.remove(jdbc,customer,second,admin);
        jdbc.update("DELETE dbo.Review WHERE MovieID=?",movie);
        jdbc.update("DELETE t FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.ShowtimeID=?",show);
        jdbc.update("UPDATE dbo.ShowtimeSeat SET Status='AVAILABLE',CurrentBookingSeatID=NULL,CurrentHoldBookingID=NULL WHERE ShowtimeID=?",show);
        jdbc.update("DELETE dbo.BookingSeat WHERE ShowtimeID=?",show);jdbc.update("UPDATE dbo.Booking SET ConfirmingPaymentAttemptID=NULL WHERE ShowtimeID=?",show);
        jdbc.update("DELETE p FROM dbo.PaymentAttempt p JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.ShowtimeID=?",show);
        jdbc.update("DELETE dbo.Booking WHERE ShowtimeID=?",show);jdbc.update("DELETE dbo.ShowtimeSeat WHERE ShowtimeID=?",show);jdbc.update("DELETE dbo.Showtime WHERE ShowtimeID=?",show);jdbc.update("DELETE dbo.Movie WHERE MovieID=?",movie);
        for(long id:new long[]{customer,second,admin}){jdbc.update("DELETE dbo.AuditRecord WHERE ActorAccountID=?",id);jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}
    }
    Reviews.Input input(int rating,String text,String version){return new Reviews.Input(rating,text,version);}
    Reviews.Own create(Movies.Actor actor,int rating){return reviews.save(actor,movie,null,input(rating,"Một bộ phim đáng để thảo luận.",null));}
    void failure(Runnable run,String code){assertThatThrownBy(run::run).isInstanceOf(Movies.Failure.class).extracting(e->((Movies.Failure)e).code).isEqualTo(code);}
    String bearer(long account,AuthService.Session session,String role){return "Bearer "+encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(),org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(account)).issuedAt(clock.current.minusSeconds(1)).expiresAt(clock.current.plusSeconds(900)).claim("family",session.family.toString()).claim("roles",List.of(role)).build())).getTokenValue();}
    @Test void eligibilityUsesConfirmedPaymentValidTicketAndExactEnd(){
        assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("NO_ELIGIBLE_TICKET");failure(()->create(one,5),"review_not_eligible");
        long booking=ticket(customer);clock.current=clock.current.minusMillis(1);assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("WAITING_FOR_END");failure(()->create(one,5),"review_not_eligible");
        clock.current=clock.current.plusMillis(1);assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("ELIGIBLE");
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status='UNKNOWN' WHERE BookingID=?",booking);assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("NO_ELIGIBLE_TICKET");
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status='SUCCEEDED' WHERE BookingID=?",booking);jdbc.update("UPDATE dbo.Booking SET Status='CANCELLED',CancelledAt=SYSUTCDATETIME() WHERE BookingID=?",booking);assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("NO_ELIGIBLE_TICKET");
        jdbc.update("UPDATE dbo.Booking SET Status='CONFIRMED' WHERE BookingID=?",booking);jdbc.update("UPDATE t SET Status='VOID',VoidedAt=? FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.BookingID=?",utc(clock.current),booking);assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("NO_ELIGIBLE_TICKET");
        ticket(customer);assertThat(reviews.personal(one,movie).eligibility()).isEqualTo("ELIGIBLE");create(one,5);
    }
    @Test void aggregateModerationEditingDeletionAndRecreationStayConsistent(){
        ticket(customer);ticket(second);var a=create(one,5);var b=create(two,2);assertThat(reviews.list(movie,0,6).summary()).isEqualTo(new Reviews.Summary(3.5,2));
        var hidden=reviews.moderate(moderator,Long.parseLong(a.review().id()),new Reviews.Moderation("HIDDEN","Nội dung cần xem xét",a.version()));assertThat(reviews.list(movie,0,6).summary()).isEqualTo(new Reviews.Summary(2.0,1));
        var own=reviews.personal(one,movie).own();assertThat(own.moderationReason()).isEqualTo("Nội dung cần xem xét");assertThat(own.review().editedAt()).isNull();
        var edited=reviews.save(one,movie,Long.valueOf(a.review().id()),input(4,"Tôi bổ sung nhận xét của mình.",own.version()));assertThat(edited.status()).isEqualTo("HIDDEN");assertThat(edited.moderationReason()).isEqualTo(own.moderationReason());assertThat(edited.review().createdAt()).isEqualTo(a.review().createdAt());assertThat(edited.review().editedAt()).isNotNull();
        var noop=reviews.save(one,movie,Long.valueOf(a.review().id()),input(4,edited.review().comment(),edited.version()));assertThat(noop.review().editedAt()).isEqualTo(edited.review().editedAt());assertThat(noop.version()).isEqualTo(edited.version());
        failure(()->create(one,3),"review_exists");failure(()->reviews.save(two,movie,Long.valueOf(a.review().id()),input(1,"Không phải bài của tôi.",edited.version())),"review_not_found");
        failure(()->reviews.delete(two,movie,Long.parseLong(a.review().id()),edited.version()),"review_not_found");
        failure(()->reviews.moderate(moderator,Long.parseLong(a.review().id()),new Reviews.Moderation("HIDDEN"," ",edited.version())),"review_reason");
        var visible=reviews.moderate(moderator,Long.parseLong(a.review().id()),new Reviews.Moderation("VISIBLE",null,edited.version()));assertThat(reviews.list(movie,0,6).summary()).isEqualTo(new Reviews.Summary(3.0,2));
        jdbc.update("UPDATE dbo.Booking SET Status='CANCELLED',CancelledAt=SYSUTCDATETIME() WHERE AccountID=? AND ShowtimeID=?",customer,show);
        failure(()->reviews.save(one,movie,Long.valueOf(a.review().id()),input(3,"Không còn điều kiện sửa.",visible.version())),"review_not_eligible");
        reviews.delete(one,movie,Long.parseLong(a.review().id()),visible.version());assertThat(reviews.personal(one,movie).own()).isNull();
        ticket(customer);create(one,5);reviews.delete(two,movie,Long.parseLong(b.review().id()),b.version());assertThat(reviews.list(movie,0,6).summary()).isEqualTo(new Reviews.Summary(5.0,1));
    }
    @Test void concurrentCreatesAndEditAgainstModerationNeverLoseState()throws Exception{
        ticket(customer);var secondSession=login(customer);var sameUser=new Movies.Actor(customer,secondSession.family);
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);Callable<String> create=()->{gate.await();try{return create(one,5).review().id();}catch(Movies.Failure e){return e.code;}};
            var x=pool.submit(create);var y=pool.submit(()->{gate.await();try{return create(sameUser,4).review().id();}catch(Movies.Failure e){return e.code;}});gate.countDown();assertThat(List.of(x.get(15,TimeUnit.SECONDS),y.get(15,TimeUnit.SECONDS))).contains("review_exists");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Review WHERE AccountID=? AND MovieID=? AND Status<>'DELETED'",Integer.class,customer,movie)).isEqualTo(1);
            var own=reviews.personal(one,movie).own();var start=new CountDownLatch(1);
            var edit=pool.submit(()->{start.await();try{reviews.save(one,movie,Long.valueOf(own.review().id()),input(3,"Nhận xét đã được bổ sung.",own.version()));return "saved";}catch(Movies.Failure e){return e.code;}});
            var hide=pool.submit(()->{start.await();try{reviews.moderate(moderator,Long.parseLong(own.review().id()),new Reviews.Moderation("HIDDEN","Kiểm duyệt song song",own.version()));return "hidden";}catch(Movies.Failure e){return e.code;}});start.countDown();var e=edit.get(15,TimeUnit.SECONDS);var h=hide.get(15,TimeUnit.SECONDS);
            assertThat(List.of(e,h)).contains("review_changed");if(h.equals("review_changed")){var fresh=reviews.personal(one,movie).own();reviews.moderate(moderator,Long.parseLong(fresh.review().id()),new Reviews.Moderation("HIDDEN","Kiểm duyệt song song",fresh.version()));}
            assertThat(reviews.personal(one,movie).own().status()).isEqualTo("HIDDEN");assertThat(reviews.list(movie,0,6).summary().total()).isZero();
        }
    }
    @Test void validationPaginationAndPublicPrivacy()throws Exception{
        ticket(customer);ticket(second);
        mvc.perform(post("/api/movies/"+movie+"/reviews").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Authorization",bearer(customer,firstSession,"CUSTOMER")).contentType("application/json").content("{\"rating\":3.5,\"comment\":\"Nhận xét đủ độ dài.\"}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("review_rating"));
        assertThat(Reviews.comment("\uFEFF  Nhận xét đủ độ dài.\r\nMột dòng khác. \uFEFF")).isEqualTo("Nhận xét đủ độ dài.\nMột dòng khác.");
        for(int rating:new int[]{0,6})failure(()->reviews.save(one,movie,null,input(rating,"Nội dung hợp lệ ở đây.",null)),"review_rating");
        failure(()->reviews.save(one,movie,null,input(5,"   ngắn   ",null)),"review_comment");assertThatThrownBy(()->Reviews.comment("x".repeat(1001))).isInstanceOf(Movies.Failure.class);
        var a=reviews.save(one,movie,null,input(5,"<script>alert('x')</script>\nNhận xét văn bản.",null));create(two,3);
        var page=reviews.list(movie,0,1);assertThat(page.items()).hasSize(1);assertThat(reviews.list(movie,1,1).items().getFirst().id()).isNotEqualTo(page.items().getFirst().id());
        mvc.perform(get("/api/movies/"+movie+"/reviews")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].email").doesNotExist()).andExpect(jsonPath("$.items[0].accountId").doesNotExist()).andExpect(jsonPath("$.items[0].booking").doesNotExist()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/movies/"+movie+"/reviews/me")).andExpect(status().isUnauthorized());mvc.perform(get("/api/admin/reviews")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/reviews").header("Authorization",bearer(customer,firstSession,"CUSTOMER"))).andExpect(status().isForbidden());
        assertThatThrownBy(()->create(null,5)).isInstanceOf(AuthFailure.class);failure(()->reviews.detail(one,Long.parseLong(a.review().id())),"forbidden");
        reviews.moderate(moderator,Long.parseLong(a.review().id()),new Reviews.Moderation("HIDDEN","Lý do riêng tư",a.version()));
        assertThat(reviews.list(movie,0,6).items()).noneMatch(r->r.id().equals(a.review().id()));assertThat(reviews.personal(two,movie).own().review().id()).isNotEqualTo(a.review().id());
        mvc.perform(get("/api/movies/"+movie+"/reviews/"+a.review().id())).andExpect(status().isUnauthorized());
    }
    @Test void reviewNotificationsDistinguishRealEditsNoopAndHiddenCycles(){
        ticket(customer);var created=create(one,4);long id=Long.parseLong(created.review().id());
        var inbox=notifications.list(moderator,false,"REVIEWS",0,50);
        assertThat(inbox.items()).anyMatch(n->n.kind().equals("REVIEW_CREATED")&&Long.toString(id).equals(n.targetReference()));
        assertThat(notifications.summary(two).unread()).isZero();
        long count=inbox.total();var noop=reviews.save(one,movie,id,input(4,created.review().comment(),created.version()));
        assertThat(notifications.list(moderator,false,"REVIEWS",0,50).total()).isEqualTo(count);
        var edit=reviews.save(one,movie,id,input(3,"Một cập nhật nhận xét thực sự.",noop.version()));
        edit=reviews.save(one,movie,id,input(5,"Một cập nhật khác cho phim.",edit.version()));
        assertThat(notifications.list(moderator,false,"REVIEWS",0,50).items().stream().filter(n->n.kind().equals("REVIEW_EDITED")).count()).isEqualTo(2);
        var hidden=reviews.moderate(moderator,id,new Reviews.Moderation("HIDDEN","Lý do kiểm duyệt thật",edit.version()));
        assertThat(notifications.list(one,false,"REVIEWS",0,50).items()).anyMatch(n->n.kind().equals("REVIEW_HIDDEN")&&n.content().contains("Lý do kiểm duyệt thật"));
        long ownCount=notifications.summary(one).unread();
        var editedHidden=reviews.save(one,movie,id,input(4,"Khách sửa nhưng bài vẫn bị ẩn.",hidden.version()));
        assertThat(notifications.summary(one).unread()).isEqualTo(ownCount);
        reviews.delete(one,movie,id,editedHidden.version());
        assertThat(notifications.list(moderator,false,"REVIEWS",0,50).items()).anyMatch(n->n.kind().equals("REVIEW_DELETED")&&n.targetType()==null&&n.content().contains(prefix));
    }

    @Test void optionalBrowserUsesRealReviewEndpoints()throws Exception{
        if(!"true".equals(System.getenv("CINEMA_REVIEWS_BROWSER")))return;
        ticket(customer);var adminSession=login(admin);
        var builder=new ProcessBuilder("node","--test","tests/reviews-live.mjs").directory(new java.io.File("../frontend")).redirectErrorStream(true);
        var env=builder.environment();env.put("CINEMA_LIVE_REVIEW_API","http://127.0.0.1:"+port);env.put("CINEMA_LIVE_REVIEW_MOVIE",Long.toString(movie));
        env.put("CINEMA_LIVE_REVIEW_TOKEN",bearer(customer,firstSession,"CUSTOMER").substring(7));env.put("CINEMA_LIVE_REVIEW_FAMILY",firstSession.family.toString());env.put("CINEMA_LIVE_REVIEW_ACCOUNT",Long.toString(customer));
        env.put("CINEMA_LIVE_REVIEW_ADMIN_TOKEN",bearer(admin,adminSession,"ADMIN").substring(7));env.put("CINEMA_LIVE_REVIEW_ADMIN_FAMILY",adminSession.family.toString());env.put("CINEMA_LIVE_REVIEW_ADMIN_ACCOUNT",Long.toString(admin));
        var process=builder.start();String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(process.waitFor(150,TimeUnit.SECONDS)).isTrue();assertThat(process.exitValue()).as(output).isZero();
    }
}
