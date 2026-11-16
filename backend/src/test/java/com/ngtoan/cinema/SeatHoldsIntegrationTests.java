package com.ngtoan.cinema;

import com.ngtoan.cinema.application.booking.SeatHolds;
import com.ngtoan.cinema.application.food.Foods;
import com.ngtoan.cinema.application.payment.Payments;
import com.ngtoan.cinema.application.payment.Refunds;
import com.ngtoan.cinema.application.payment.RefundStore;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.rooms.Rooms;
import com.ngtoan.cinema.application.showtimes.Showtimes;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.*;

class SeatHoldsIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired JdbcTemplate jdbc;
    @Autowired SeatHolds holds;
    @Autowired Rooms rooms;
    @Autowired Foods foods;
    @Autowired Payments payments;
    @Autowired com.ngtoan.cinema.application.payment.Orders orders;
    @Autowired Refunds refunds;
    @Autowired com.ngtoan.cinema.application.payment.AdminTransactions transactions;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean com.ngtoan.cinema.infrastructure.payment.Vnpay gateway;
    @Autowired Showtimes showtimes;
    @Autowired TestClock clock;
    @Autowired RefundStore refundStore;
    @Autowired com.ngtoan.cinema.application.notifications.Notifications notifications;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired com.ngtoan.cinema.application.showtimes.ShowtimeStore schedule;
    private long show, movie, first, second, admin, room;
    private Instant instant;
    private static final String TEST_SECRET="isolated-vnpay-fixture";

    @DynamicPropertySource
    static void sandboxFixture(DynamicPropertyRegistry registry) {
        registry.add("CINEMA_VNPAY_MODE",()->"sandbox");
        registry.add("CINEMA_VNPAY_REFUND_ENABLED",()->"true");
        registry.add("CINEMA_VNPAY_AUTO_PROCESSING_ENABLED",()->"true");
        registry.add("cinema.refunds.worker-delay-ms",()->"86400000");
        registry.add("cinema.payments.worker-delay-ms",()->"86400000");
        registry.add("CINEMA_VNPAY_TMN_CODE",()->"FIXTURE1");
        registry.add("CINEMA_VNPAY_HASH_SECRET",()->TEST_SECRET);
    }

    @BeforeEach void setup() {
        org.mockito.Mockito.doReturn(Map.of()).when(gateway).query(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doReturn(RefundStore.Result.unknown()).when(gateway)
            .sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doReturn(RefundStore.Result.unknown()).when(gateway)
            .queryRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        instant = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        clock.current = instant;
        room = jdbc.queryForObject("SELECT RoomID FROM dbo.Room WHERE Name=N'Phòng 07'", Long.class);
        movie = jdbc.queryForObject("""
            INSERT dbo.Movie(Title,DurationMinutes,AgeRating,Status,ReleaseDate)
            OUTPUT inserted.MovieID VALUES(N'Hold test',90,'P','PUBLISHED',?)
            """, Long.class, LocalDate.now(ZoneOffset.UTC));
        show = jdbc.queryForObject("""
            INSERT dbo.Showtime(MovieID,RoomID,StartAt,EndAt,CleanupMinutes,Status)
            OUTPUT inserted.ShowtimeID VALUES(?,?,?,?,30,'OPEN')
            """, Long.class, movie, room, utc(instant.plusSeconds(1200)), utc(instant.plusSeconds(6600)));
        first = account();
        second = account();
        // Admin-only alerts must have a recipient even in a freshly bootstrapped CI database.
        admin = account();
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",admin);
    }

    @Test void commonTicketUsesSnapshotsAndLegacyCodeRemainsStableAcrossConcurrentReads() throws Exception {
        var seat=holds.snapshot(first,show).seats().stream().filter(s->s.places()==2).findFirst().orElseThrow();
        var hold=save(first,UUID.randomUUID(),seat.id());
        long booking=Long.parseLong(hold.id());
        var food=foods.read(first,booking);
        var product=foods.menu(true).getFirst();
        var priced=foods.change(first,booking,foodChange(food.revision(),hold.generation(),product.id(),"2",product.price().intValueExact())).order();
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),priced.revision()),"127.0.0.1");
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='PAYMENT_CONFIRMED'",Integer.class,first,booking)).isZero();
        assertThat(payments.ipn(callback(checkout,priced.total()))).isEqualTo("00");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='PAYMENT_CONFIRMED'",Integer.class,first,booking)).isEqualTo(1);
        var view=payments.view(first,booking).presentation();
        assertThat(view.ticketCount()).isEqualTo(1);
        assertThat(view.places()).isEqualTo(2);
        assertThat(view.electronicTicket().payload()).contains("CINEMA\nMa ve: CN-","\nPhim: Hold test",product.name()+" x2");
        assertThat(view.electronicTicket().payload()).doesNotContain("@example.test","SUCCEEDED","VALID");
        jdbc.update("UPDATE dbo.Movie SET Title=N'Changed later' WHERE MovieID=?",movie);
        assertThat(payments.view(first,booking).presentation().info().title()).isEqualTo("Hold test");
        assertThatThrownBy(()->payments.view(second,booking)).isInstanceOf(Movies.Failure.class);
        assertThat(orders.page(second,"ALL",0,8).items()).isEmpty();
        // Simulate a pre-V15 confirmed booking without inventing historical metadata.
        jdbc.update("UPDATE dbo.Booking SET MovieTitleSnapshot=NULL,RoomNameSnapshot=NULL WHERE BookingID=?",booking);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->payments.view(first,booking).presentation());
            var b=pool.submit(()->payments.view(first,booking).presentation());
            assertThat(a.get(15,TimeUnit.SECONDS).electronicTicket().code()).isEqualTo(view.electronicTicket().code());
            assertThat(b.get(15,TimeUnit.SECONDS).electronicTicket().code()).isEqualTo(view.electronicTicket().code());
        }
        assertThat(payments.view(first,booking).presentation().info().legacyMetadata()).isTrue();
        assertThat(orders.page(first,"UPCOMING",0,8).items()).hasSize(1);
        clock.current=instant.plusSeconds(1200);
        assertThat(orders.page(first,"UPCOMING",0,8).items()).isEmpty();
        assertThat(orders.page(first,"HISTORY",0,8).items()).hasSize(1);
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNotNull();
        var end=jdbc.queryForObject("SELECT EndAt FROM dbo.Showtime WHERE ShowtimeID=?",java.time.LocalDateTime.class,show).toInstant(java.time.ZoneOffset.UTC);
        clock.current=end.minusMillis(1);
        assertThat(payments.view(first,booking).presentation().showEnded()).isFalse();
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNotNull();
        clock.current=end;
        assertThat(payments.view(first,booking).presentation().showEnded()).isTrue();
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
    }

    @Test void unpaidOrdersStayOutOfEveryTabButOwnedPendingDetailRemainsAccessible() {
        var firstSeat=holds.snapshot(first,show).seats().stream().filter(s->s.places()==1).findFirst().orElseThrow();
        var one=save(first,UUID.randomUUID(),firstSeat.id());
        holds.release(first,Long.parseLong(one.id()),UUID.randomUUID(),one.generation());
        var two=save(first,UUID.randomUUID(),firstSeat.id());
        var page=orders.page(first,"ALL",0,1);
        assertThat(page.total()).isZero();
        assertThat(page.items()).isEmpty();
        assertThat(orders.page(first,"HISTORY",0,8).items()).isEmpty();
        assertThat(orders.page(first,"UPCOMING",0,8).items()).isEmpty();
        assertThat(payments.view(first,Long.parseLong(two.id())).presentation().electronicTicket()).isNull();
        assertThat(orders.detail(first,Long.parseLong(two.id())).info().id()).isEqualTo(two.id());
        assertThatThrownBy(()->payments.view(second,Long.parseLong(two.id()))).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(()->orders.detail(second,Long.parseLong(two.id()))).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(()->orders.page(first,"bad",0,8)).isInstanceOf(Movies.Failure.class);
    }

    @Test void pendingFailedUnknownAndExpiredWithoutReceiptNeverEnterTheList() {
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        for(String state:List.of("PENDING","FAILED","UNKNOWN")) {
            jdbc.update("UPDATE dbo.PaymentAttempt SET Status=? WHERE BookingID=?",state,booking);
            for(String tab:List.of("ALL","UPCOMING","HISTORY")) {
                var page=orders.page(first,tab,0,1);assertThat(page.total()).isZero();assertThat(page.items()).isEmpty();
            }
            assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
        }
        clock.current=hold.expiresAt();holds.expire();
        assertThat(orders.page(first,"ALL",0,8).items()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.PaymentAttempt WHERE BookingID=?",String.class,booking)).isEqualTo("UNKNOWN");
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
    }

    @Test void paidOrdersAreFilteredBeforePagingAndPartitionedAcrossUpcomingAndHistory() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",utc(instant.plusSeconds(10800)),utc(instant.plusSeconds(16200)),show);
        var one=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().stream().filter(s->s.places()==1).findFirst().orElseThrow().id());
        var checkout=payments.start(first,Long.parseLong(one.id()),new Payments.Request(one.generation(),"0"),"127.0.0.1");
        assertThat(payments.ipn(callback(checkout,one.total()))).isEqualTo("00");
        var two=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().stream().filter(s->s.places()==1&&s.status().equals("AVAILABLE")).findFirst().orElseThrow().id());
        checkout=payments.start(first,Long.parseLong(two.id()),new Payments.Request(two.generation(),"0"),"127.0.0.1");
        var secondReceipt=callback(checkout,two.total());secondReceipt.put("vnp_TransactionNo","123457");sign(secondReceipt);
        assertThat(payments.ipn(secondReceipt)).isEqualTo("00");
        // The newest row is unpaid: filtering after OFFSET would leave the first page empty.
        var unpaid=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().stream().filter(s->s.places()==1&&s.status().equals("AVAILABLE")).findFirst().orElseThrow().id());
        var page=orders.page(first,"ALL",0,1);assertThat(page.total()).isEqualTo(2);assertThat(page.items()).hasSize(1);
        assertThat(page.items().getFirst().info().id()).isEqualTo(two.id());
        assertThat(orders.page(first,"ALL",1,1).items().getFirst().info().id()).isEqualTo(one.id());
        assertThat(orders.page(second,"ALL",0,8).total()).isZero();
        assertThat(orders.page(first,"UPCOMING",0,8).total()).isEqualTo(2);assertThat(orders.page(first,"HISTORY",0,8).total()).isZero();
        clock.current=instant.plusSeconds(10800);
        assertThat(orders.page(first,"UPCOMING",0,8).total()).isZero();assertThat(orders.page(first,"HISTORY",0,8).total()).isEqualTo(2);
        clock.current=instant;
        payments.cancel(first,Long.parseLong(one.id()));
        for(String state:List.of("PENDING","PROCESSING","UNKNOWN","FAILED","SUCCEEDED")) {
            // Isolated refund fixtures only: list membership must not depend on refund progress.
            jdbc.update("UPDATE r SET Status=?,SucceededAt=CASE WHEN ?='SUCCEEDED' THEN ? ELSE NULL END FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID WHERE p.BookingID=?",state,state,utc(clock.current),Long.parseLong(one.id()));
            assertThat(orders.page(first,"ALL",0,8).total()).isEqualTo(2);
            assertThat(orders.page(first,"HISTORY",0,8).items()).extracting(c->c.info().id()).containsExactly(one.id());
        }
        // A historical receipt still counts if a future integration changes the current payment status.
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status='UNKNOWN' WHERE BookingID=?",Long.parseLong(one.id()));
        assertThat(orders.page(first,"HISTORY",0,8).total()).isEqualTo(1);
        // A paid future booking without a valid ticket must not disappear from both tabs.
        jdbc.update("UPDATE t SET Status='VOID',VoidedAt=? FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.BookingID=?",utc(clock.current),Long.parseLong(two.id()));
        assertThat(orders.page(first,"UPCOMING",0,8).total()).isZero();assertThat(orders.page(first,"HISTORY",0,8).total()).isEqualTo(2);
        assertThat(payments.view(first,Long.parseLong(two.id())).presentation().electronicTicket()).isNull();
        assertThat(orders.page(first,"ALL",0,8).items()).noneMatch(c->c.info().id().equals(unpaid.id()));
    }

    private long account() {
        String email = UUID.randomUUID() + "@example.test";
        return jdbc.queryForObject("""
            INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified)
            OUTPUT inserted.AccountID VALUES(N'Hold test',?,?,'CUSTOMER','ACTIVE','test-only',1)
            """, Long.class, email, email.toUpperCase(Locale.ROOT));
    }

    @AfterEach void cleanup() {
        NotificationTestCleanup.remove(jdbc,first,second,admin);
        jdbc.update("DELETE dbo.OutboxEvent WHERE EventType='PAYMENT_SEATS_SOLD' AND AggregateReference=?",Long.toString(show));
        jdbc.update("DELETE t FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.ShowtimeID=?", show);
        jdbc.update("""
            DELETE a FROM dbo.RefundAttempt a JOIN dbo.Refund r ON r.RefundID=a.RefundID
            JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID
            JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.ShowtimeID=?
            """,show);
        jdbc.update("UPDATE dbo.Booking SET ConfirmingPaymentAttemptID=NULL WHERE ShowtimeID=?",show);
        jdbc.update("DELETE r FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.ShowtimeID=?",show);
        jdbc.update("DELETE p FROM dbo.PaymentAttempt p JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.ShowtimeID=?", show);
        jdbc.update("DELETE dbo.IdempotencyRequest WHERE AccountID IN (?,?)", first, second);
        jdbc.update("""
            UPDATE dbo.ShowtimeSeat SET Status='AVAILABLE',CurrentHoldBookingID=NULL,CurrentHoldGeneration=NULL,HoldExpiresAt=NULL,CurrentBookingSeatID=NULL
            WHERE ShowtimeID=? AND Status IN ('HELD','SOLD')
            """, show);
        jdbc.update("DELETE dbo.BookingSeat WHERE ShowtimeID=?", show);
        jdbc.update("DELETE f FROM dbo.BookingFood f JOIN dbo.Booking b ON b.BookingID=f.BookingID WHERE b.ShowtimeID=?", show);
        jdbc.update("DELETE dbo.Booking WHERE ShowtimeID=?", show);
        jdbc.update("DELETE dbo.ShowtimeSeat WHERE ShowtimeID=?", show);
        jdbc.update("DELETE dbo.ShowtimePrice WHERE ShowtimeID=?", show);
        jdbc.update("DELETE dbo.Showtime WHERE ShowtimeID=?", show);
        jdbc.update("DELETE dbo.Movie WHERE MovieID=?", movie);
        jdbc.update("DELETE dbo.Account WHERE AccountID IN (?,?,?)", first, second,admin);
    }

    @Test void cancelledShowNotificationIsPerAffectedOrderAndDoesNotEnablePaidShowCancellation() throws Exception {
        var snapshot=holds.snapshot(first,show);var couple=snapshot.seats().stream().filter(s->s.places()==2).findFirst().orElseThrow();
        var paid=save(first,UUID.randomUUID(),couple.id());long booking=Long.parseLong(paid.id());
        var checkout=payments.start(first,booking,new Payments.Request(paid.generation(),"0"),"127.0.0.1");assertThat(payments.ipn(callback(checkout,paid.total()))).isEqualTo("00");
        save(second,UUID.randomUUID(),holds.snapshot(second,show).seats().stream().filter(s->s.status().equals("AVAILABLE")&&s.places()==1).findFirst().orElseThrow().id());
        assertThatThrownBy(()->showtimes.cancel(show,new Showtimes.Action(adminShow().version(),"Test fixture"))).isInstanceOf(Movies.Failure.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE BookingID=? AND Kind='SHOW_CANCELLED'",Integer.class,booking)).isZero();
        // Notification handler fixture only; production still blocks cancelling a paid show above.
        jdbc.update("UPDATE dbo.Showtime SET Status='CANCELLED',CancellationReason=N'Lý do rạp hủy trong fixture' WHERE ShowtimeID=?",show);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(t->{notifications.showCancelled(show);notifications.showCancelled(show);});
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='SHOW_CANCELLED'",Integer.class,first,booking)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND Kind='SHOW_CANCELLED'",Integer.class,second)).isZero();
    }

    @Test void notificationOutboxRollsBackWithPaymentAndRepeatedChecksDoNotSpam() throws Exception {
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");var fields=callback(checkout,hold.total());
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(t->{assertThat(payments.ipn(fields)).isEqualTo("00");t.setRollbackOnly();});
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE BookingID=?",Integer.class,booking)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE TargetType='Booking' AND TargetReference=?",Integer.class,Long.toString(booking))).isZero();
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
        clock.current=instant.plusSeconds(61);payments.reconcile();
        long alerts=jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE BookingID=? AND AccountID=? AND Kind='PAYMENT_CHECKING'",Long.class,booking,admin);assertThat(alerts).isEqualTo(1);
        clock.current=clock.current.plusSeconds(31);String ref=jdbc.queryForObject("SELECT CONVERT(varchar(36),MerchantReference) FROM dbo.PaymentAttempt WHERE BookingID=?",String.class,booking).replace("-","").toLowerCase(Locale.ROOT);payments.reconcileOne(ref);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE BookingID=? AND AccountID=? AND Kind='PAYMENT_CHECKING'",Long.class,booking,admin)).isEqualTo(alerts);
        assertThat(payments.ipn(fields)).isEqualTo("00");assertThat(payments.ipn(fields)).isEqualTo("02");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE TargetType='Booking' AND TargetReference=? AND Action='BOOKING_CONFIRMED' AND ActorKind='SYSTEM'",Integer.class,Long.toString(booking))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE TargetType='PaymentAttempt' AND Action='PAYMENT_SUCCEEDED' AND TargetReference IN (SELECT CONVERT(varchar(20),PaymentAttemptID) FROM dbo.PaymentAttempt WHERE BookingID=?)",Integer.class,booking)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='PAYMENT_CONFIRMED'",Integer.class,first,booking)).isEqualTo(1);
    }

    @Test void signedPaymentConfirmsCoupleAndIssuesBothTicketsOnce() throws Exception {
        var seat=holds.snapshot(first,show).seats().stream().filter(s->s.places()==2).findFirst().orElseThrow();
        var hold=save(first,UUID.randomUUID(),seat.id());
        long booking=Long.parseLong(hold.id());
        var order=foods.read(first,booking);
        var product=foods.menu(true).getFirst();
        var priced=foods.change(first,booking,foodChange(order.revision(),hold.generation(),product.id(),"1",product.price().intValueExact())).order();
        assertThatThrownBy(()->payments.start(first,booking,new Payments.Request(hold.generation(),order.revision()),"127.0.0.1"))
            .isInstanceOfSatisfying(Movies.Failure.class,error->assertThat(error.code).isEqualTo("payment_snapshot_changed"));
        var request=new Payments.Request(hold.generation(),priced.revision());
        var checkout=payments.start(first,booking,request,"127.0.0.1");
        var sent=new HashMap<String,String>();
        for(String part:java.net.URI.create(checkout.url()).getRawQuery().split("&")) {
            String[] pair=part.split("=",2);
            sent.put(pair[0],java.net.URLDecoder.decode(pair[1],java.nio.charset.StandardCharsets.UTF_8));
        }
        var snapshot=jdbc.queryForMap("SELECT PayTxnRef,PayCreateDate,PayTmnCode FROM dbo.PaymentAttempt WHERE BookingID=?",booking);
        assertThat(snapshot.get("PayTxnRef")).isEqualTo(sent.get("vnp_TxnRef"));
        assertThat(snapshot.get("PayCreateDate")).isEqualTo(sent.get("vnp_CreateDate"));
        assertThat(snapshot.get("PayTmnCode")).isEqualTo(sent.get("vnp_TmnCode"));
        assertThat(payments.start(first,booking,request,"127.0.0.2")).isEqualTo(checkout);
        assertThat(payments.view(first,booking).state()).isEqualTo("CHECKING");
        assertThat(payments.view(first,booking).tickets()).isEmpty();
        assertThatThrownBy(()->payments.view(second,booking)).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(()->holds.release(first,booking,UUID.randomUUID(),hold.generation())).isInstanceOf(Movies.Failure.class);
        var fields=callback(checkout,priced.total());
        fields.put("vnp_SecureHash","invalid");
        assertThat(payments.ipn(fields)).isEqualTo("97");
        fields.put("vnp_Amount","100");
        sign(fields);
        assertThat(payments.ipn(fields)).isEqualTo("04");
        fields=callback(checkout,priced.total());
        var callback=fields;
        try(var pool=Executors.newFixedThreadPool(2)) {
            var one=pool.submit(()->payments.ipn(callback));
            var two=pool.submit(()->payments.ipn(callback));
            assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder("00","02");
        }
        assertThat(payments.view(first,booking).tickets()).hasSize(2);
        assertThat(payments.view(first,booking).total()).isEqualByComparingTo(priced.total());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.ShowtimeSeat WHERE ShowtimeID=? AND Status='SOLD'",Integer.class,show)).isEqualTo(2);
    }

    @Test void cancellationAtCutoffAndRefundTimeoutReconciliationAreAtomic() throws Exception {
        instant=Instant.parse("2026-11-03T16:59:00Z");
        clock.current=instant;
        var start=instant.plusSeconds(3720);
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",utc(start),utc(start.plusSeconds(5400)),show);
        var seat=holds.snapshot(first,show).seats().stream().filter(s->s.places()==2).findFirst().orElseThrow();
        var hold=save(first,UUID.randomUUID(),seat.id());
        long booking=Long.parseLong(hold.id());
        var order=foods.read(first,booking);
        var product=foods.menu(true).getFirst();
        var priced=foods.change(first,booking,foodChange(order.revision(),hold.generation(),
            product.id(),"1",product.price().intValueExact())).order();
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),priced.revision()),"127.0.0.1");
        var ipn=callback(checkout,priced.total());
        assertThat(payments.ipn(ipn)).isEqualTo("00");
        assertThatThrownBy(()->payments.cancel(second,booking))
            .isInstanceOfSatisfying(Movies.Failure.class,error->assertThat(error.code).isEqualTo("booking_missing"));

        clock.current=start.minusSeconds(3600).plusMillis(1);
        assertThatThrownBy(()->payments.cancel(first,booking))
            .isInstanceOfSatisfying(Movies.Failure.class,error->assertThat(error.code).isEqualTo("cancel_unavailable"));
        assertThatThrownBy(()->payments.cancel(first,booking)).isInstanceOf(Movies.Failure.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='CANCEL_REJECTED'",Integer.class,first,booking)).isEqualTo(1);
        clock.current=start.minusSeconds(3600);
        Payments.Cancellation cancelled;
        try (var pool=Executors.newFixedThreadPool(2)) {
            var one=pool.submit(()->payments.cancel(first,booking));
            var two=pool.submit(()->payments.cancel(first,booking));
            cancelled=one.get(15,TimeUnit.SECONDS);
            assertThat(two.get(15,TimeUnit.SECONDS).id()).isEqualTo(cancelled.id());
        }
        assertThat(cancelled.amount()).isEqualByComparingTo(priced.total());
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
        assertThat(orders.page(first,"UPCOMING",0,8).items()).isEmpty();
        assertThat(orders.page(first,"HISTORY",0,8).items()).hasSize(1);
        assertThat(payments.ipn(ipn)).isEqualTo("02");
        var view=payments.view(first,booking);
        assertThat(view.state()).isEqualTo("CANCELLED");
        assertThat(view.tickets()).hasSize(2).allMatch(t->"VOID".equals(t.status()));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.ShowtimeSeat WHERE ShowtimeID=? AND Status='SOLD'",Integer.class,show)).isZero();
        long refund=Long.parseLong(cancelled.id());
        long payment=Long.parseLong(refunds.detail(refund).refund().payment());
        var ledger=transactions.detail(com.ngtoan.cinema.application.payment.AdminTransactionStore.Kind.PAYMENTS,payment);
        assertThat(ledger.booking().status()).isEqualTo("CANCELLED");
        assertThat(ledger.selected().status()).isEqualTo("SUCCEEDED");
        assertThat(ledger.tickets()).hasSize(2).allMatch(t->"VOID".equals(t.status()) && t.voidedAt()!=null);
        assertThat(ledger.lines()).hasSize(3);
        assertThat(ledger.refunds()).extracting(RefundStore.Refund::id).containsExactly(cancelled.id());
        assertThat(transactions.list(com.ngtoan.cinema.application.payment.AdminTransactionStore.Kind.BOOKINGS,null,first,null)
            .rows()).extracting(com.ngtoan.cinema.application.payment.AdminTransactionStore.Row::id).contains(Long.toString(booking));
        assertThat(transactions.list(com.ngtoan.cinema.application.payment.AdminTransactionStore.Kind.BOOKINGS,null,second,null).rows()).isEmpty();
        assertThat(jdbc.queryForList("SELECT EventType FROM dbo.RevenueEvent WHERE PaymentAttemptID=?",String.class,payment))
            .containsExactly("SALE");

        var entered=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(call->{
            entered.countDown();
            if (!release.await(10,TimeUnit.SECONDS)) throw new AssertionError("refund request remained blocked");
            throw new org.springframework.web.client.ResourceAccessException("simulated timeout");
        }).when(gateway).sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());

        try (var pool=Executors.newSingleThreadExecutor()) {
            var worker=pool.submit(refunds::runDue);
            try {
                assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(()->refunds.act(refund,"retry")).isInstanceOf(Movies.Failure.class);
                assertThatThrownBy(()->refunds.act(refund,"reconcile")).isInstanceOf(Movies.Failure.class);
            } finally { release.countDown(); }
            worker.get(15,TimeUnit.SECONDS);
        }
        assertThat(refunds.detail(refund).refund().status()).isEqualTo("UNKNOWN");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='REFUND_SUCCEEDED'",Integer.class,first,booking)).isZero();
        assertThat(refunds.detail(refund).attempts().getFirst().response()).isEqualTo("PROVIDER_UNREACHABLE");
        assertThatThrownBy(()->refunds.act(refund,"retry")).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(()->refunds.act(refund,"reconcile")).isInstanceOf(Movies.Failure.class);
        clock.current=clock.current.plusSeconds(31);
        assertThat(refunds.detail(refund).refund().nextCheckAt()).isAfter(clock.instant());
        org.mockito.Mockito.doReturn(RefundStore.Result.unknown("UNVERIFIED_RESPONSE")).when(gateway)
            .queryRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        assertThat(refunds.act(refund,"reconcile").attempts().getFirst().response()).isEqualTo("UNVERIFIED_RESPONSE");
        assertThat(refunds.detail(refund).attempts()).hasSize(1);
        clock.current=clock.current.plusSeconds(31);
        org.mockito.Mockito.doReturn(new RefundStore.Result("FAILED","09","8833")).when(gateway)
            .queryRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        assertThat(refunds.act(refund,"reconcile").refund().canRetry()).isTrue();
        org.mockito.Mockito.doReturn(new RefundStore.Result("SUCCEEDED","00","8834")).when(gateway)
            .sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        var completed=refunds.act(refund,"retry");
        assertThat(completed.refund().status()).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='CANCEL_APPROVED'",Integer.class,first,booking)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=? AND BookingID=? AND Kind='REFUND_SUCCEEDED'",Integer.class,first,booking)).isEqualTo(1);
        assertThat(completed.refund().paymentStatus()).isEqualTo("SUCCEEDED");
        assertThat(completed.attempts()).extracting(RefundStore.History::result).containsExactly("SUCCEEDED","FAILED");
        assertThatThrownBy(()->refunds.act(refund,"retry")).isInstanceOf(Movies.Failure.class);
        assertThat(payments.cancel(first,booking).succeededAt()).isEqualTo(completed.refund().succeededAt());
        assertThat(jdbc.queryForList("SELECT VietnamDate FROM dbo.RevenueEvent WHERE PaymentAttemptID=? ORDER BY OccurredAt",
            java.sql.Date.class,payment)).containsExactly(java.sql.Date.valueOf("2026-11-03"),java.sql.Date.valueOf("2026-11-04"));
        assertThat(jdbc.queryForObject("SELECT SUM(Amount) FROM dbo.RevenueEvent WHERE PaymentAttemptID=?",BigDecimal.class,payment))
            .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test void expiredRefundQueryLeaseCannotOverwriteTheNextQueryResult() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",
            utc(instant.plusSeconds(7200)),utc(instant.plusSeconds(12600)),show);
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        assertThat(payments.ipn(callback(checkout,hold.total()))).isEqualTo("00");
        long refund=Long.parseLong(payments.cancel(first,booking).id());
        refunds.runDue();
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        clock.current=clock.current.plusSeconds(31);
        var oldQuery=tx.execute(status->{
            schedule.lockSchedule();
            return refundStore.claim(refund,"reconcile",utc(clock.current));
        });
        assertThat(oldQuery).isNotNull();
        clock.current=clock.current.plusSeconds(61);
        var newQuery=tx.execute(status->{
            schedule.lockSchedule();
            return refundStore.claim(refund,"reconcile",utc(clock.current));
        });
        assertThat(newQuery).isNotNull();
        tx.executeWithoutResult(status->{
            schedule.lockSchedule();
            refundStore.complete(oldQuery,new RefundStore.Result("SUCCEEDED","00","old"),utc(clock.current));
        });
        assertThat(refundStore.get(refund).status()).isEqualTo("UNKNOWN");
        tx.executeWithoutResult(status->{
            schedule.lockSchedule();
            refundStore.complete(newQuery,new RefundStore.Result("SUCCEEDED","00","new"),utc(clock.current));
            refundStore.complete(oldQuery,new RefundStore.Result("FAILED","09","old"),utc(clock.current));
        });
        assertThat(refundStore.get(refund).status()).isEqualTo("SUCCEEDED");
        assertThat(refundStore.history(refund)).hasSize(1);
        assertThat(refundStore.history(refund).getFirst().providerReference()).isEqualTo("new");
    }

    @Test void automaticPausePreservesFinancialStateWhilePayIpnAndManualActionsStillWork() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",
            utc(instant.plusSeconds(7200)),utc(instant.plusSeconds(12600)),show);
        org.mockito.Mockito.doReturn(false).when(gateway).automaticProcessingEnabled();
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        assertThat(checkout.url()).contains("vnp_Command=pay");
        clock.current=clock.current.plusSeconds(61);
        payments.reconcile();
        refunds.runDue();
        org.mockito.Mockito.verify(gateway,org.mockito.Mockito.never()).query(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        assertThat(jdbc.queryForObject("SELECT CheckCount FROM dbo.PaymentAttempt WHERE BookingID=?",Integer.class,booking)).isZero();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.PaymentAttempt WHERE BookingID=?",String.class,booking)).isEqualTo("PENDING");
        assertThat(payments.view(first,booking).automaticProcessingEnabled()).isFalse();
        assertThat(payments.ipn(callback(checkout,hold.total()))).isEqualTo("00");
        long refund=Long.parseLong(payments.cancel(first,booking).id());
        refunds.runDue();
        assertThat(refunds.detail(refund).automaticProcessingEnabled()).isFalse();
        assertThat(refundStore.get(refund).status()).isEqualTo("PENDING");
        assertThat(refundStore.history(refund)).isEmpty();
        org.mockito.Mockito.verify(gateway,org.mockito.Mockito.never()).sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doReturn(true).when(gateway).automaticProcessingEnabled();
        refunds.runDue();
        assertThat(refundStore.get(refund).status()).isEqualTo("UNKNOWN");
        assertThat(refundStore.history(refund)).hasSize(1);
        var request=jdbc.queryForObject("SELECT RequestReference FROM dbo.RefundAttempt WHERE RefundID=?",String.class,refund);
        org.mockito.Mockito.doReturn(false).when(gateway).automaticProcessingEnabled();
        clock.current=clock.current.plusSeconds(301);
        refunds.runDue();
        org.mockito.Mockito.verify(gateway,org.mockito.Mockito.never()).queryRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        assertThat(refunds.act(refund,"reconcile").refund().status()).isEqualTo("UNKNOWN");
        assertThat(jdbc.queryForObject("SELECT RequestReference FROM dbo.RefundAttempt WHERE RefundID=?",String.class,refund)).isEqualTo(request);
        assertThat(refundStore.history(refund)).hasSize(1);
        assertThatThrownBy(()->refunds.act(refund,"retry")).isInstanceOf(Movies.Failure.class);
        org.mockito.Mockito.verify(gateway,org.mockito.Mockito.times(1)).sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
    }

    @Test void legacyFailedRefundWithoutPaySnapshotCannotAdvertiseOrCreateRetry() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",
            utc(instant.plusSeconds(7200)),utc(instant.plusSeconds(12600)),show);
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        assertThat(payments.ipn(callback(checkout,hold.total()))).isEqualTo("00");
        long refund=Long.parseLong(payments.cancel(first,booking).id());
        org.mockito.Mockito.doReturn(new RefundStore.Result("FAILED","09","fixture-rejected"))
            .when(gateway).sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        refunds.runDue();
        assertThat(refundStore.get(refund).canRetry()).isTrue();
        jdbc.update("UPDATE dbo.PaymentAttempt SET PayTxnRef=NULL,PayCreateDate=NULL,PayTmnCode=NULL WHERE BookingID=?",booking);
        assertThat(refundStore.get(refund).canRetry()).isFalse();
        assertThatThrownBy(()->refunds.act(refund,"retry"))
            .isInstanceOfSatisfying(Movies.Failure.class,error->assertThat(error.code).isEqualTo("refund_retry_unavailable"));
        assertThat(refundStore.history(refund)).hasSize(1);
        assertThat(refundStore.get(refund).status()).isEqualTo("FAILED");
        org.mockito.Mockito.verify(gateway,org.mockito.Mockito.times(1)).sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
    }

    @Test void refundAutomaticQueriesStopAtBudgetButManualReconciliationRemainsAvailable() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",
            utc(instant.plusSeconds(7200)),utc(instant.plusSeconds(12600)),show);
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        assertThat(payments.ipn(callback(checkout,hold.total()))).isEqualTo("00");
        long refund=Long.parseLong(payments.cancel(first,booking).id());
        refunds.runDue();
        org.mockito.Mockito.doReturn(RefundStore.Result.unknown("UNVERIFIED_PROVIDER_CODE_99"))
            .when(gateway).queryRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        for (int i=0;i<15;i++) {
            clock.current=clock.current.plusSeconds(301);
            refunds.runDue();
        }
        assertThat(jdbc.queryForObject("SELECT AutoQueryCount FROM dbo.Refund WHERE RefundID=?",Integer.class,refund)).isEqualTo(12);
        assertThat(refundStore.due(utc(clock.current))).doesNotContain(refund);
        assertThat(refundStore.get(refund).nextCheckAt()).isNull();
        assertThat(refunds.act(refund,"reconcile").refund().status()).isEqualTo("UNKNOWN");
        assertThat(refundStore.history(refund)).hasSize(1);
        assertThatThrownBy(()->refunds.act(refund,"retry")).isInstanceOf(Movies.Failure.class);
    }

    @Test void latePaymentLeavesReallocatedSeatAlone() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",utc(instant.plusSeconds(1800)),utc(instant.plusSeconds(7200)),show);
        var seat=holds.snapshot(first,show).seats().getFirst();
        var hold=save(first,UUID.randomUUID(),seat.id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        clock.current=hold.expiresAt();
        holds.expire();
        var replacement=save(second,UUID.randomUUID(),seat.id());
        assertThat(orders.page(first,"ALL",0,8).items()).isEmpty();
        var fields=callback(checkout,hold.total());
        assertThat(payments.ipn(fields)).isEqualTo("00");
        assertThat(payments.ipn(fields)).isEqualTo("02");
        assertThat(payments.view(first,booking).state()).isEqualTo("LATE_PAYMENT");
        assertThat(payments.view(first,booking).refundState()).isEqualTo("PENDING");
        assertThat(payments.view(first,booking).tickets()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE BookingID=? AND Kind='PAYMENT_CONFIRMED'",Integer.class,booking)).isZero();
        assertThat(orders.page(first,"ALL",0,8).items()).extracting(c->c.info().id()).containsExactly(hold.id());
        assertThat(orders.page(first,"HISTORY",0,8).total()).isEqualTo(1);
        assertThat(orders.page(first,"UPCOMING",0,8).items()).isEmpty();
        assertThat(payments.view(first,booking).presentation().electronicTicket()).isNull();
        assertThat(holds.snapshot(second,show).order()).isEqualTo(replacement);
    }

    @Test void expiryAndPaymentAtTheDeadlineNeverSellTheSeat() throws Exception {
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        var fields=callback(checkout,hold.total());
        clock.current=hold.expiresAt();
        try(var pool=Executors.newFixedThreadPool(2)) {
            var expiry=pool.submit(()->holds.expire());
            var ipn=pool.submit(()->payments.ipn(fields));
            expiry.get(15,TimeUnit.SECONDS);
            assertThat(ipn.get(15,TimeUnit.SECONDS)).isEqualTo("00");
        }
        assertThat(payments.view(first,booking).state()).isEqualTo("LATE_PAYMENT");
        assertThat(payments.view(first,booking).tickets()).isEmpty();
    }

    @Test void queryTimeoutKeepsUnknownAndConcurrentIpnCannotDuplicateTickets() throws Exception {
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var request=new Payments.Request(hold.generation(),"0");
        var checkout=payments.start(first,booking,request,"127.0.0.1");
        jdbc.update("UPDATE dbo.PaymentAttempt SET NextCheckAt=? WHERE BookingID=?",utc(instant),booking);
        org.mockito.Mockito.doThrow(new org.springframework.web.client.ResourceAccessException("fixture timeout"))
            .when(gateway).query(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        payments.reconcile();
        assertThat(payments.view(first,booking).state()).isEqualTo("CHECKING");
        assertThatThrownBy(()->payments.start(first,booking,request,"127.0.0.1"))
            .isInstanceOfSatisfying(Movies.Failure.class,error->assertThat(error.code).isEqualTo("payment_checking"));
        var callback=callback(checkout,hold.total());
        var missing=new TreeMap<>(callback);
        missing.put("vnp_TxnRef",UUID.randomUUID().toString().replace("-",""));
        sign(missing);
        assertThat(payments.ipn(missing)).isEqualTo("01");
        clock.current=instant.plusSeconds(31);
        var queryStarted=new CountDownLatch(1);
        var gate=new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation->{ queryStarted.countDown(); gate.await(15,TimeUnit.SECONDS); return callback; })
            .when(gateway).query(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        try(var pool=Executors.newFixedThreadPool(2)) {
            var query=pool.submit(()->payments.reconcileOne(callback.get("vnp_TxnRef")));
            assertThat(queryStarted.await(15,TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(()->payments.reconcileOne(callback.get("vnp_TxnRef")))
                .isInstanceOfSatisfying(Movies.Failure.class,error->assertThat(error.code).isEqualTo("payment_checking"));
            assertThat(payments.ipn(callback)).isEqualTo("00");
            gate.countDown();
            query.get(15,TimeUnit.SECONDS);
        }
        assertThat(payments.view(first,booking).tickets()).hasSize(1);
    }

    @Test void previouslyFailedAttemptThatLaterPaysCreatesOneExcessRefund() throws Exception {
        var hold=save(first,UUID.randomUUID(),holds.snapshot(first,show).seats().getFirst().id());
        long booking=Long.parseLong(hold.id());
        var request=new Payments.Request(hold.generation(),"0");
        var firstAttempt=payments.start(first,booking,request,"127.0.0.1");
        var cancelled=callback(firstAttempt,hold.total());
        cancelled.put("vnp_TransactionStatus","02");
        cancelled.put("vnp_ResponseCode","24");
        sign(cancelled);
        assertThat(payments.ipn(cancelled)).isEqualTo("00");
        assertThat(payments.view(first,booking).canPay()).isTrue();
        var retry=payments.start(first,booking,request,"127.0.0.1");
        assertThat(retry).isNotEqualTo(firstAttempt);
        assertThat(payments.ipn(callback(retry,hold.total()))).isEqualTo("00");
        var excess=callback(firstAttempt,hold.total());
        excess.put("vnp_TransactionNo","987654");
        sign(excess);
        assertThat(payments.ipn(excess)).isEqualTo("00");
        assertThat(payments.ipn(excess)).isEqualTo("02");
        assertThat(payments.view(first,booking).tickets()).hasSize(1);
        var refund=refunds.list(booking).getFirst();
        assertThat(refund.reason()).isEqualTo("EXCESS_PAYMENT");
        assertThat(orders.page(first,"ALL",0,1).total()).isEqualTo(1);
        assertThat(orders.page(first,"ALL",0,1).items()).extracting(c->c.info().id()).containsExactly(hold.id());
        org.mockito.Mockito.doReturn(new RefundStore.Result("SUCCEEDED","00","8899")).when(gateway)
            .sendRefund(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        refunds.runDue();
        assertThat(refunds.detail(Long.parseLong(refund.id())).refund().status()).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForList("SELECT EventType FROM dbo.RevenueEvent WHERE PaymentAttemptID=?",String.class,
            Long.parseLong(refund.payment()))).isEmpty();
    }

    private Map<String,String> callback(Payments.Checkout checkout,BigDecimal total) throws Exception {
        String ref=java.net.URI.create(checkout.url()).getRawQuery().split("vnp_TxnRef=")[1].split("&")[0];
        var fields=new TreeMap<>(Map.of("vnp_TmnCode","FIXTURE1","vnp_TxnRef",ref,"vnp_Amount",total.movePointRight(2).toBigIntegerExact().toString(),
            "vnp_ResponseCode","00","vnp_TransactionStatus","00","vnp_TransactionNo","123456"));
        sign(fields);
        return fields;
    }

    private void sign(Map<String,String> fields) throws Exception {
        fields.remove("vnp_SecureHash");
        var data=new StringJoiner("&");
        new TreeMap<>(fields).forEach((key,value)->data.add(key+"="+value));
        var mac=javax.crypto.Mac.getInstance("HmacSHA512");
        mac.init(new javax.crypto.spec.SecretKeySpec(TEST_SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8),"HmacSHA512"));
        fields.put("vnp_SecureHash",HexFormat.of().formatHex(mac.doFinal(data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }

    @Test void foodLotsKeepAcceptedPricesAndReleaseSerializesWithSave() throws Exception {
        long product = jdbc.queryForObject("""
            INSERT dbo.FoodProduct(Name,Category,CurrentPrice,Status)
            OUTPUT inserted.FoodProductID VALUES(N'QA food','DRINK',35000,'AVAILABLE')
            """, Long.class);
        String key = Long.toString(product);
        try {
            var seat = holds.snapshot(first, show).seats().getFirst();
            var hold = save(first, UUID.randomUUID(), seat.id());
            long booking = Long.parseLong(hold.id());
            var initial = foods.read(first, booking);
            assertThatThrownBy(() -> foods.read(second, booking)).isInstanceOf(Movies.Failure.class);
            assertThatThrownBy(() -> foods.change(second, booking, foodChange(initial.revision(), hold.generation(), key, "1", 35000)))
                .isInstanceOf(Movies.Failure.class);
            assertThatThrownBy(() -> foods.change(first, booking, foodChange(initial.revision(), hold.generation(), key, "11", 35000)))
                .isInstanceOf(Movies.Failure.class);
            assertThatThrownBy(() -> foods.change(first, booking, foodChange(initial.revision(), hold.generation(), key, "1.5", 35000)))
                .isInstanceOf(Movies.Failure.class);
            var ten = foods.change(first, booking, foodChange(initial.revision(), hold.generation(), key, "10", 35000)).order();
            assertThat(ten.foodTotal()).isEqualByComparingTo("350000");
            assertThatThrownBy(() -> foods.change(first, booking, foodChange(initial.revision(), hold.generation(), key, "1", 35000)))
                .isInstanceOfSatisfying(Movies.Failure.class, failure -> assertThat(failure.code).isEqualTo("food_changed"));
            var saved = foods.change(first, booking, foodChange(ten.revision(), hold.generation(), key, "1", 35000)).order();
            foods.save(product, new Foods.Input("QA renamed", "DRINK", "", null, BigDecimal.valueOf(40000), true));
            var quote = foods.change(first, booking, foodChange(saved.revision(), hold.generation(), key, "2", 35000));
            assertThat(quote.quote()).singleElement().satisfies(item -> assertThat(item.price()).isEqualByComparingTo("40000"));
            assertThat(quote.order()).isEqualTo(saved);
            foods.save(product, new Foods.Input("QA renamed", "DRINK", "", null, BigDecimal.valueOf(42000), true));
            var secondQuote = foods.change(first, booking, foodChange(saved.revision(), hold.generation(), key, "2", 40000));
            assertThat(secondQuote.quote()).singleElement().satisfies(item -> assertThat(item.price()).isEqualByComparingTo("42000"));
            var mixed = foods.change(first, booking, foodChange(saved.revision(), hold.generation(), key, "2", 42000)).order();
            assertThat(mixed.items()).extracting("name").containsExactly("QA food", "QA renamed");
            assertThat(mixed.foodTotal()).isEqualByComparingTo("77000");
            assertThat(holds.detail(first, booking).total()).isEqualByComparingTo(mixed.total());
            foods.save(product, new Foods.Input("QA renamed", "DRINK", "", null, BigDecimal.valueOf(40000), false));
            assertThat(foods.menu(true)).noneMatch(item -> item.id().equals(key));
            assertThatThrownBy(() -> foods.change(first, booking, foodChange(mixed.revision(), hold.generation(), key, "3", 40000)))
                .isInstanceOf(Movies.Failure.class);
            var reduced = foods.change(first, booking, foodChange(mixed.revision(), hold.generation(), key, "1", 40000)).order();
            assertThat(reduced.foodTotal()).isEqualByComparingTo("35000");
            assertThat(holds.detail(first, booking).expiresAt()).isEqualTo(hold.expiresAt());
            var gate = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var release = pool.submit(() -> {
                    gate.await();
                    holds.release(first, booking, UUID.randomUUID(), hold.generation());
                    return true;
                });
                var update = pool.submit(() -> {
                    gate.await();
                    try {
                        foods.change(first, booking, foodChange(reduced.revision(), hold.generation(), key, "0", 40000));
                        return true;
                    } catch (Movies.Failure failure) {
                        assertThat(failure.code).isEqualTo("hold_expired");
                        return false;
                    }
                });
                gate.countDown();
                assertThat(release.get(15, TimeUnit.SECONDS)).isTrue();
                int expectedLots = update.get(15, TimeUnit.SECONDS) ? 0 : 1;
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.BookingFood WHERE BookingID=?", Integer.class, booking))
                    .isEqualTo(expectedLots);
                assertThatThrownBy(() -> foods.read(first, booking)).isInstanceOf(Movies.Failure.class);
            }
        } finally {
            jdbc.update("DELETE dbo.BookingFood WHERE FoodProductID=?", product);
            jdbc.update("DELETE dbo.FoodProduct WHERE FoodProductID=?", product);
        }
    }

    @Test void foodUpdateAtExpiryCannotChangeOrder() throws Exception {
        var seat = holds.snapshot(first, show).seats().getFirst();
        var hold = save(first, UUID.randomUUID(), seat.id());
        long booking = Long.parseLong(hold.id());
        var order = foods.read(first, booking);
        var product = foods.menu(true).getFirst();
        clock.current = hold.expiresAt();
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var expiry = pool.submit(() -> { gate.await(); holds.expire(); return true; });
            var update = pool.submit(() -> {
                gate.await();
                assertThatThrownBy(() -> foods.change(first, booking,
                    foodChange(order.revision(), hold.generation(), product.id(), "1", product.price().intValueExact())))
                    .isInstanceOfSatisfying(Movies.Failure.class, failure -> assertThat(failure.code).isEqualTo("hold_expired"));
                return true;
            });
            gate.countDown();
            assertThat(expiry.get(15, TimeUnit.SECONDS)).isTrue();
            assertThat(update.get(15, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.BookingFood WHERE BookingID=?", Integer.class, booking)).isZero();
        assertThat(holds.detail(first, booking).total()).isEqualByComparingTo(order.total());
    }

    @Test void foodUpdatesFromTwoTabsCannotOverwriteEachOther() throws Exception {
        var seat = holds.snapshot(first, show).seats().getFirst();
        var hold = save(first, UUID.randomUUID(), seat.id());
        long booking = Long.parseLong(hold.id());
        var order = foods.read(first, booking);
        var product = foods.menu(true).getFirst();
        var gate = new CountDownLatch(1);
        java.util.function.IntFunction<Callable<Integer>> tab = quantity -> () -> {
            gate.await();
            try {
                foods.change(first, booking, foodChange(order.revision(), hold.generation(), product.id(),
                    Integer.toString(quantity), product.price().intValueExact()));
                return quantity;
            } catch (Movies.Failure failure) {
                assertThat(failure.code).isEqualTo("food_changed");
                return 0;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(tab.apply(1));
            var two = pool.submit(tab.apply(2));
            gate.countDown();
            int firstResult = one.get(15, TimeUnit.SECONDS);
            int secondResult = two.get(15, TimeUnit.SECONDS);
            assertThat(firstResult == 0 ^ secondResult == 0).isTrue();
            assertThat(foods.read(first, booking).items()).singleElement()
                .satisfies(lot -> assertThat(lot.quantity()).isEqualTo(firstResult + secondResult));
        }
    }

    private static Foods.Change foodChange(String revision, int generation,
        String product, String quantity, int acceptedPrice) {
        return new Foods.Change(revision, generation,
            Map.of(product, new BigDecimal(quantity)), Map.of(product, BigDecimal.valueOf(acceptedPrice)));
    }

    @Test void couplePriceIdempotencyConflictsAndGeneration() {
        var snapshot = holds.snapshot(first, show);
        var couple = snapshot.seats().stream().filter(seat -> seat.places() == 2).findFirst().orElseThrow();
        var single = snapshot.seats().getFirst();
        var key = UUID.randomUUID();
        var order = save(first, key, couple.id());
        assertThat(order.total()).isEqualByComparingTo("180000");
        long id = Long.parseLong(order.id());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.BookingSeat WHERE BookingID=?", Integer.class, id)).isEqualTo(2);
        assertThat(save(first, key, couple.id())).isEqualTo(order);
        assertThat(save(first, UUID.randomUUID(), single.id())).isEqualTo(order);
        assertThatThrownBy(() -> save(first, key, single.id())).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(() -> save(second, UUID.randomUUID(), single.id(), couple.id())).isInstanceOf(Movies.Failure.class);
        assertThat(holds.snapshot(second, show).order()).isNull();
        jdbc.update("""
            UPDATE price SET UnitPrice=80001.50 FROM dbo.ShowtimePrice price JOIN dbo.SeatType t ON t.SeatTypeID=price.SeatTypeID
            WHERE price.ShowtimeID=? AND t.Name=N'Thường'
            """, show);
        var other = save(second, UUID.randomUUID(), single.id());
        assertThat(other.total()).isEqualByComparingTo("80001.50");
        assertThatThrownBy(() -> showtimes.cancel(show, new Showtimes.Action("0", "Kiểm thử")))
            .isInstanceOfSatisfying(Movies.Failure.class, failure -> assertThat(failure.code).isEqualTo("showtime_in_use"));
        assertThatThrownBy(() -> holds.change(first, id, UUID.randomUUID(), new SeatHolds.Request(List.of(single.id()), order.generation())))
            .isInstanceOf(Movies.Failure.class);
        assertThat(holds.detail(first, id)).isEqualTo(order);
        assertThatThrownBy(() -> holds.detail(second, id)).isInstanceOf(Movies.Failure.class);
        holds.release(second, Long.parseLong(other.id()), UUID.randomUUID(), other.generation());
        var changed = holds.change(first, id, UUID.randomUUID(), new SeatHolds.Request(List.of(single.id()), order.generation()));
        assertThat(changed.expiresAt()).isEqualTo(order.expiresAt());
        assertThat(changed.generation()).isEqualTo(order.generation() + 1);
        assertThatThrownBy(() -> holds.release(first, id, UUID.randomUUID(), order.generation())).isInstanceOf(Movies.Failure.class);
        assertThat(holds.detail(first, id)).isEqualTo(changed);
    }

    @Test void concurrentRequestsHaveOneWinnerAndDeadlineIsStrict() throws Exception {
        var seat = holds.snapshot(first, show).seats().getFirst();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> attempt(start, first, seat.id()));
            var two = pool.submit(() -> attempt(start, second, seat.id()));
            start.countDown();
            assertThat(one.get(15, TimeUnit.SECONDS)).isNotEqualTo(two.get(15, TimeUnit.SECONDS));
        }
        var order = holds.snapshot(first, show).order();
        if (order == null) order = holds.snapshot(second, show).order();
        assertThat(order.expiresAt()).isEqualTo(instant.truncatedTo(java.time.temporal.ChronoUnit.MILLIS).plusSeconds(300));
        clock.current = order.expiresAt();
        holds.expire();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.Booking WHERE BookingID=?", String.class,
            Long.parseLong(order.id()))).isEqualTo("EXPIRED");
        assertThat(holds.snapshot(first, show).order()).isNull();
        assertThat(holds.snapshot(second, show).order()).isNull();
        assertThatThrownBy(() -> save(first, UUID.randomUUID(), seat.id())).isInstanceOf(Movies.Failure.class);
        assertThat(holds.snapshot(first, show).seats().getFirst().status()).isEqualTo("AVAILABLE");
    }

    @Test void maintenanceAndCustomerHoldCannotBothWin() throws Exception {
        var seat = holds.snapshot(first, show).seats().getFirst();
        long physical = jdbc.queryForObject("SELECT SeatID FROM dbo.ShowtimeSeat WHERE ShowtimeSeatID=?",
            Long.class, Long.parseLong(seat.id()));
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var customer = pool.submit(() -> attempt(gate, first, seat.id()));
            var maintenance = pool.submit(() -> {
                gate.await();
                try { rooms.changeSeat(room, physical, true, false); return true; }
                catch (Movies.Failure failure) { assertThat(failure.code).isEqualTo("seat_in_use"); return false; }
            });
            gate.countDown();
            assertThat(customer.get(15, TimeUnit.SECONDS)).isNotEqualTo(maintenance.get(15, TimeUnit.SECONDS));
        } finally {
            var physicalSeat = rooms.detail(room).seats().stream().filter(item -> item.id().equals(Long.toString(physical))).findFirst().orElseThrow();
            if (!physicalSeat.active()) rooms.changeSeat(room, physical, false, true);
        }
    }

    @Test void sameAccountUsesOneOrderAndExpiredSeatsCanBeHeldAgain() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",
            utc(instant.plusSeconds(3600)), utc(instant.plusSeconds(9000)), show);
        var seats = holds.snapshot(first, show).seats();
        var couples = seats.stream().filter(seat -> seat.places() == 2).limit(5).toList();
        assertThatThrownBy(() -> save(first, UUID.randomUUID(), couples.stream().map(SeatHolds.Position::id).toArray(String[]::new)))
            .isInstanceOf(Movies.Failure.class);
        var seat = couples.getFirst();
        String half = jdbc.queryForObject("""
            SELECT b.ShowtimeSeatID FROM dbo.ShowtimeSeat a JOIN dbo.RoomCouple c ON c.FirstSeatID=a.SeatID
            JOIN dbo.ShowtimeSeat b ON b.ShowtimeID=a.ShowtimeID AND b.SeatID=c.SecondSeatID
            WHERE a.ShowtimeSeatID=?
            """, String.class, Long.parseLong(seat.id()));
        assertThatThrownBy(() -> save(first, UUID.randomUUID(), half)).isInstanceOf(Movies.Failure.class);
        var gate = new CountDownLatch(1);
        SeatHolds.Order original;
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> { gate.await(); return save(first, UUID.randomUUID(), seat.id()); });
            var two = pool.submit(() -> { gate.await(); return save(first, UUID.randomUUID(), seat.id()); });
            gate.countDown();
            original = one.get(15, TimeUnit.SECONDS);
            assertThat(two.get(15, TimeUnit.SECONDS)).isEqualTo(original);
        }
        long physical = jdbc.queryForObject("SELECT SeatID FROM dbo.ShowtimeSeat WHERE ShowtimeSeatID=?", Long.class, Long.parseLong(seat.id()));
        assertThatThrownBy(() -> rooms.changeSeat(room, physical, true, false)).isInstanceOf(Movies.Failure.class);
        clock.current = original.expiresAt();
        var replacement = save(second, UUID.randomUUID(), seat.id());
        assertThat(replacement.id()).isNotEqualTo(original.id());
        assertThatThrownBy(() -> holds.release(first, Long.parseLong(original.id()), UUID.randomUUID(), original.generation()))
            .isInstanceOf(Movies.Failure.class);
        assertThat(holds.snapshot(second, show).order()).isEqualTo(replacement);
    }

    private boolean attempt(CountDownLatch start, long owner, String seat) throws InterruptedException {
        start.await();
        try { save(owner, UUID.randomUUID(), seat); return true; }
        catch (Movies.Failure failure) { assertThat(failure.code).isEqualTo("seat_unavailable"); return false; }
    }

    private SeatHolds.Order save(long owner, UUID key, String... ids) {
        return holds.save(owner, show, null, key, new SeatHolds.Request(List.of(ids), null));
    }

    private static LocalDateTime utc(Instant instant) { return LocalDateTime.ofInstant(instant, ZoneOffset.UTC); }

    @Test void releasedHistorySurvivesRoomChangeAndCancellation() {
        var snapshot = holds.snapshot(first, show);
        var order = save(first, UUID.randomUUID(), snapshot.seats().getFirst().id());
        assertThat(adminShow().canEdit()).isFalse();
        long otherRoom = jdbc.queryForObject("SELECT RoomID FROM dbo.Room WHERE Name=N'Phòng 06'", Long.class);
        assertThatThrownBy(() -> showtimes.save(show, edit(otherRoom, adminShow().version())))
            .isInstanceOfSatisfying(Movies.Failure.class, failure -> assertThat(failure.code).isEqualTo("showtime_in_use"));
        var released = holds.release(first, Long.parseLong(order.id()), UUID.randomUUID(), order.generation());
        assertThat(adminShow().canEdit()).isTrue();
        showtimes.save(show, edit(otherRoom, adminShow().version()));
        var newMap = holds.snapshot(first, show);
        assertThat(newMap.room()).isEqualTo("Phòng 06");
        assertThat(newMap.seats()).noneMatch(seat -> seat.id().equals(snapshot.seats().getFirst().id()));
        assertThat(holds.detail(first, Long.parseLong(order.id()))).isEqualTo(released);
        showtimes.cancel(show, new Showtimes.Action(adminShow().version(), "Kiểm thử"));
        assertThat(adminShow().status().name()).isEqualTo("CANCELLED");
    }

    @Test void expiredHoldAllowsCancellationBeforeWorkerRuns() {
        var order = save(first, UUID.randomUUID(), holds.snapshot(first, show).seats().getFirst().id());
        clock.current = order.expiresAt();
        assertThat(adminShow().canEdit()).isTrue();
        showtimes.cancel(show, new Showtimes.Action(adminShow().version(), "Kiểm thử"));
        assertThat(adminShow().status().name()).isEqualTo("CANCELLED");
        assertThat(holds.detail(first, Long.parseLong(order.id())).seats()).isEqualTo(order.seats());
    }

    @Test void unresolvedPaymentAndValidTicketBlockChangesAfterRelease() {
        var order = save(first, UUID.randomUUID(), holds.snapshot(first, show).seats().getFirst().id());
        long booking = Long.parseLong(order.id());
        holds.release(first, booking, UUID.randomUUID(), order.generation());
        jdbc.update("""
            INSERT dbo.PaymentAttempt(BookingID,Provider,MerchantReference,Amount,Currency,Status)
            VALUES(?,'VNPAY',NEWID(),80000,'VND','PENDING')
            """, booking);
        assertThat(adminShow().canEdit()).isFalse();
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status='UNKNOWN' WHERE BookingID=?", booking);
        assertThatThrownBy(() -> showtimes.cancel(show, new Showtimes.Action(adminShow().version(), "Kiểm thử")))
            .isInstanceOfSatisfying(Movies.Failure.class, failure -> assertThat(failure.code).isEqualTo("showtime_in_use"));
        jdbc.update("UPDATE dbo.PaymentAttempt SET Status='FAILED' WHERE BookingID=?", booking);
        assertThat(adminShow().canEdit()).isTrue();
        jdbc.update("""
            INSERT dbo.Ticket(BookingSeatID,TicketCode,Status,IssuedAt)
            SELECT BookingSeatID,NEWID(),'VALID',SYSUTCDATETIME() FROM dbo.BookingSeat WHERE BookingID=?
            """, booking);
        assertThat(adminShow().canEdit()).isFalse();
    }

    @Test void editAndHoldUsingSameShowVersionCannotBothWin() throws Exception { raceWithAdmin(false); }
    @Test void cancellationAndHoldCannotBothWin() throws Exception { raceWithAdmin(true); }

    private void raceWithAdmin(boolean cancel) throws Exception {
        var snapshot = holds.snapshot(first, show);
        var input = edit(room, snapshot.version());
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var customer = pool.submit(() -> {
                gate.await();
                try {
                    holds.save(first, show, null, UUID.randomUUID(),
                        new SeatHolds.Request(List.of(snapshot.seats().getFirst().id()), null, snapshot.version()));
                    return true;
                } catch (Movies.Failure failure) {
                    assertThat(failure.code).isIn("showtime_changed", "sales_closed");
                    return false;
                }
            });
            var admin = pool.submit(() -> {
                gate.await();
                try {
                    if (cancel) showtimes.cancel(show, new Showtimes.Action(snapshot.version(), "Kiểm thử"));
                    else showtimes.save(show, input);
                    return true;
                } catch (Movies.Failure failure) {
                    assertThat(failure.code).isEqualTo("showtime_in_use");
                    return false;
                }
            });
            gate.countDown();
            assertThat(customer.get(15, TimeUnit.SECONDS)).isNotEqualTo(admin.get(15, TimeUnit.SECONDS));
        }
    }

    private Showtimes.Input edit(long targetRoom, String version) {
        return new Showtimes.Input(movie, targetRoom, instant.plusSeconds(1250).atZone(Showtimes.VIETNAM).toLocalDateTime(), version);
    }

    private Showtimes.View adminShow() {
        var date = instant.plusSeconds(1200).atZone(Showtimes.VIETNAM).toLocalDate();
        return showtimes.list(date, movie, null, null, false).getFirst();
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean @Primary TestClock testClock() { return new TestClock(); }
    }

    static class TestClock extends Clock {
        volatile Instant current = Instant.now();
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(current, zone); }
        @Override public Instant instant() { return current; }
    }
}
