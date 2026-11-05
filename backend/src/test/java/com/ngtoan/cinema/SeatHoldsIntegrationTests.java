package com.ngtoan.cinema;

import com.ngtoan.cinema.application.booking.SeatHolds;
import com.ngtoan.cinema.application.food.Foods;
import com.ngtoan.cinema.application.payment.Payments;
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
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean com.ngtoan.cinema.infrastructure.payment.Vnpay gateway;
    @Autowired Showtimes showtimes;
    @Autowired TestClock clock;
    private long show, movie, first, second, room;
    private Instant instant;
    private static final String TEST_SECRET="isolated-vnpay-fixture";

    @DynamicPropertySource
    static void sandboxFixture(DynamicPropertyRegistry registry) {
        registry.add("CINEMA_VNPAY_MODE",()->"sandbox");
        registry.add("CINEMA_VNPAY_TMN_CODE",()->"FIXTURE1");
        registry.add("CINEMA_VNPAY_HASH_SECRET",()->TEST_SECRET);
    }

    @BeforeEach void setup() {
        org.mockito.Mockito.doReturn(Map.of()).when(gateway).query(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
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
    }

    private long account() {
        String email = UUID.randomUUID() + "@example.test";
        return jdbc.queryForObject("""
            INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified)
            OUTPUT inserted.AccountID VALUES(N'Hold test',?,?,'CUSTOMER','ACTIVE','test-only',1)
            """, Long.class, email, email.toUpperCase(Locale.ROOT));
    }

    @AfterEach void cleanup() {
        jdbc.update("DELETE dbo.OutboxEvent WHERE EventType='PAYMENT_SEATS_SOLD' AND AggregateReference=?",Long.toString(show));
        jdbc.update("DELETE t FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.ShowtimeID=?", show);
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
        jdbc.update("DELETE dbo.Account WHERE AccountID IN (?,?)", first, second);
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

    @Test void latePaymentLeavesReallocatedSeatAlone() throws Exception {
        jdbc.update("UPDATE dbo.Showtime SET StartAt=?,EndAt=? WHERE ShowtimeID=?",utc(instant.plusSeconds(1800)),utc(instant.plusSeconds(7200)),show);
        var seat=holds.snapshot(first,show).seats().getFirst();
        var hold=save(first,UUID.randomUUID(),seat.id());
        long booking=Long.parseLong(hold.id());
        var checkout=payments.start(first,booking,new Payments.Request(hold.generation(),"0"),"127.0.0.1");
        clock.current=hold.expiresAt();
        holds.expire();
        var replacement=save(second,UUID.randomUUID(),seat.id());
        var fields=callback(checkout,hold.total());
        assertThat(payments.ipn(fields)).isEqualTo("00");
        assertThat(payments.ipn(fields)).isEqualTo("02");
        assertThat(payments.view(first,booking).state()).isEqualTo("LATE_PAYMENT");
        assertThat(payments.view(first,booking).refundState()).isEqualTo("PENDING");
        assertThat(payments.view(first,booking).tickets()).isEmpty();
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
        jdbc.update("UPDATE dbo.PaymentAttempt SET NextCheckAt=? WHERE BookingID=?",utc(instant),booking);
        var queryStarted=new CountDownLatch(1);
        var gate=new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation->{ queryStarted.countDown(); gate.await(15,TimeUnit.SECONDS); return callback; })
            .when(gateway).query(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
        try(var pool=Executors.newFixedThreadPool(2)) {
            var query=pool.submit(()->payments.reconcile());
            assertThat(queryStarted.await(15,TimeUnit.SECONDS)).isTrue();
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
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID WHERE p.BookingID=? AND r.Reason='EXCESS_PAYMENT'",Integer.class,booking)).isEqualTo(1);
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
