package com.ngtoan.cinema;
import com.ngtoan.cinema.application.reporting.*;import com.ngtoan.cinema.application.auth.*;import com.ngtoan.cinema.application.movies.Movies;import com.ngtoan.cinema.application.showtimes.Showtimes;import com.ngtoan.cinema.application.booking.SeatHoldStore;
import com.ngtoan.cinema.application.payment.Payments;
import java.util.*;import java.time.*;import java.math.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.zip.*;
import org.junit.jupiter.api.*;import org.springframework.beans.factory.annotation.Autowired;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.security.crypto.password.PasswordEncoder;import org.springframework.test.web.servlet.MockMvc;import org.springframework.boot.test.context.TestConfiguration;import org.springframework.context.annotation.*;
import static org.assertj.core.api.Assertions.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="CINEMA_VNPAY_REFUND_ENABLED=false") @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class ReportsIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired Reports reports;@Autowired JdbcTemplate jdbc;@Autowired AuthService auth;@Autowired PasswordEncoder passwords;@Autowired MockMvc mvc;@Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;@Autowired SeatHoldStore inventory;@Autowired Showtimes showtimes;@Autowired ReportingClock clock;
    @Autowired Payments payments;
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @org.springframework.test.context.DynamicPropertySource static void frontend(org.springframework.test.context.DynamicPropertyRegistry r){r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4281");r.add("cinema.auth.cookie-secure",()->"false");r.add("cinema.auth.local-http",()->"true");}
    long admin,customer,movie,room,show,food;Movies.Actor actor;AuthService.Session session;String prefix;List<Long> shows=new ArrayList<>(),bookings=new ArrayList<>();
    static final LocalDate DAY=LocalDate.of(2030,11,10);static final Instant ASOF=Instant.parse("2030-11-10T12:00:00Z");
    @TestConfiguration static class ClockConfig {@Bean @Primary ReportingClock reportingClock(){return new ReportingClock();}}
    static class ReportingClock extends Clock {volatile Instant current=ASOF;public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return Clock.fixed(current,zone);}public Instant instant(){return current;}}
    @BeforeEach void setup(){clock.current=ASOF;prefix="report-"+UUID.randomUUID();admin=account("ADMIN");customer=account("CUSTOMER");session=auth.login(prefix+admin+"@example.test","Report test 12345",prefix);actor=new Movies.Actor(admin,session.family);
        room=jdbc.queryForObject("SELECT RoomID FROM dbo.Room WHERE Name=N'Phòng 07'",Long.class);
        movie=jdbc.queryForObject("INSERT dbo.Movie(Title,DurationMinutes,AgeRating,Status,ReleaseDate) OUTPUT inserted.MovieID VALUES(?,90,'P','PUBLISHED','2026-01-01')",Long.class,prefix);
        show=show("2030-11-10T01:30:00Z",4,"OPEN");food=jdbc.queryForObject("INSERT dbo.FoodProduct(Name,Category,Description,CurrentPrice,Status) OUTPUT inserted.FoodProductID VALUES(?,'DRINK',N'fixture',30000,'AVAILABLE')",Long.class,prefix);
    }
    long account(String role){String temp=UUID.randomUUID()+"@example.test";long id=jdbc.queryForObject("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) OUTPUT inserted.AccountID VALUES(?,?,?,?,'ACTIVE',?,1)",Long.class,prefix,temp,temp.toUpperCase(Locale.ROOT),role,passwords.encode("Report test 12345"));String email=prefix+id+"@example.test";jdbc.update("UPDATE dbo.Account SET Email=?,NormalizedEmail=? WHERE AccountID=?",email,email.toUpperCase(Locale.ROOT),id);return id;}
    long show(String at,Integer capacity,String status){var start=Instant.parse(at);long id=jdbc.queryForObject("INSERT dbo.Showtime(MovieID,RoomID,StartAt,EndAt,CleanupMinutes,Status,SalesCapacitySnapshot,CapacityRoomID,CapacityCapturedAt) OUTPUT inserted.ShowtimeID VALUES(?,?,?,?,30,?,?,?,?)",Long.class,movie,room,utc(start),utc(start.plusSeconds(5400)),status,capacity,capacity==null?null:room,capacity==null?null:utc(ASOF.minusSeconds(86400)));shows.add(id);inventory.inventory(id);return id;}
    long booking(long show,String status,Instant confirmed,BigDecimal total){long id=jdbc.queryForObject("INSERT dbo.Booking(BookingCode,AccountID,ShowtimeID,TotalAmount,Currency,Status,ConfirmedAt,CancelledAt,HoldExpiresAt,HoldGeneration) OUTPUT inserted.BookingID VALUES(NEWID(),?,?,?,'VND',?,?,?,?,2)",Long.class,customer,show,total,status,confirmed==null?null:utc(confirmed),status.equals("CANCELLED")?utc(ASOF):null,utc(ASOF.plusSeconds(300)));bookings.add(id);return id;}
    long payment(long booking,String status,Instant succeeded,long amount){return jdbc.queryForObject("INSERT dbo.PaymentAttempt(BookingID,Provider,MerchantReference,Amount,Currency,Status,SucceededAt) OUTPUT inserted.PaymentAttemptID VALUES(?,'VNPAY',NEWID(),?,'VND',?,?)",Long.class,booking,amount,status,succeeded==null?null:utc(succeeded));}
    long order(long show,String status,Instant confirmed,int places,boolean couple,long ticketAmount,long foodAmount){long id=booking(show,status,confirmed,BigDecimal.valueOf(ticketAmount+foodAmount));long p=payment(id,"SUCCEEDED",confirmed,ticketAmount+foodAmount);jdbc.update("UPDATE dbo.Booking SET ConfirmingPaymentAttemptID=? WHERE BookingID=?",p,id);
        var positions=jdbc.queryForList("SELECT TOP(?) ss.ShowtimeSeatID FROM dbo.ShowtimeSeat ss WHERE ss.ShowtimeID=? AND NOT EXISTS(SELECT 1 FROM dbo.BookingSeat b JOIN dbo.Booking x ON x.BookingID=b.BookingID WHERE b.ShowtimeSeatID=ss.ShowtimeSeatID AND x.Status='CONFIRMED') ORDER BY ss.ShowtimeSeatID",Long.class,places,show);
        int pricedSeats = couple ? places - 1 : places;
        for (int n = 0; n < places; n++) {
            long price = couple && n == 1 ? 0 : ticketAmount / pricedSeats;
            if (n == 0) price += ticketAmount % pricedSeats;
            long bs = jdbc.queryForObject("INSERT dbo.BookingSeat(BookingID,ShowtimeID,ShowtimeSeatID,SeatCodeSnapshot,SeatTypeNameSnapshot,UnitPriceSnapshot,HoldGeneration) OUTPUT inserted.BookingSeatID SELECT ?,ShowtimeID,ShowtimeSeatID,SeatCodeSnapshot,?,?,2 FROM dbo.ShowtimeSeat WHERE ShowtimeSeatID=?",
                Long.class, id, couple && n < 2 ? "Đôi" : "Thường", price, positions.get(n));
            jdbc.update("INSERT dbo.Ticket(BookingSeatID,TicketCode,Status,IssuedAt,VoidedAt) VALUES(?,NEWID(),?,?,?)",
                bs, status.equals("CANCELLED") ? "VOID" : "VALID", utc(confirmed), status.equals("CANCELLED") ? utc(ASOF) : null);
        }
        if(foodAmount>0){jdbc.update("INSERT dbo.BookingFood(BookingID,FoodProductID,ProductNameSnapshot,Quantity,UnitPriceSnapshot) VALUES(?,?,N'Tên món cũ',2,50000),(?,?,N'=Tên món mới',1,?)",id,food,id,food,foodAmount-100000);}return id;
    }
    long confirming(long b){return jdbc.queryForObject("SELECT ConfirmingPaymentAttemptID FROM dbo.Booking WHERE BookingID=?",Long.class,b);}
    void refund(long p,String reason,String status,Instant done,long amount){jdbc.update("INSERT dbo.Refund(PaymentAttemptID,RefundCode,Reason,Amount,Currency,Status,SucceededAt) VALUES(?,NEWID(),?,?,'VND',?,?)",p,reason,amount,status,done==null?null:utc(done));}
    static LocalDateTime utc(Instant at){return LocalDateTime.ofInstant(at,ZoneOffset.UTC);}static BigDecimal decimal(Object value){return new BigDecimal(value.toString());}
    Reports.Result report(LocalDate from,LocalDate to){return reports.report(actor,from,to,"day",movie,room,0,20);}
    @AfterEach void cleanup(){NotificationTestCleanup.remove(jdbc,admin,customer);for(long s:shows){jdbc.update("DELETE dbo.AuditRecord WHERE TargetType='Showtime' AND TargetReference=?",Long.toString(s));jdbc.update("DELETE dbo.OutboxEvent WHERE AggregateType='Showtime' AND AggregateReference=?",Long.toString(s));jdbc.update("UPDATE dbo.ShowtimeSeat SET CurrentBookingSeatID=NULL,CurrentHoldBookingID=NULL,CurrentHoldGeneration=NULL,HoldExpiresAt=NULL,Status='AVAILABLE' WHERE ShowtimeID=?",s);jdbc.update("DELETE t FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID WHERE bs.ShowtimeID=?",s);}
        for(long b:bookings){jdbc.update("UPDATE dbo.Booking SET ConfirmingPaymentAttemptID=NULL WHERE BookingID=?",b);jdbc.update("DELETE a FROM dbo.RefundAttempt a JOIN dbo.Refund r ON r.RefundID=a.RefundID JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID WHERE p.BookingID=?",b);jdbc.update("DELETE r FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID WHERE p.BookingID=?",b);jdbc.update("DELETE dbo.PaymentAttempt WHERE BookingID=?",b);jdbc.update("DELETE dbo.BookingFood WHERE BookingID=?",b);jdbc.update("DELETE dbo.BookingSeat WHERE BookingID=?",b);jdbc.update("DELETE dbo.Booking WHERE BookingID=?",b);}
        for(long s:shows){jdbc.update("DELETE dbo.ShowtimeSeat WHERE ShowtimeID=?",s);jdbc.update("DELETE dbo.ShowtimePrice WHERE ShowtimeID=?",s);jdbc.update("DELETE dbo.Showtime WHERE ShowtimeID=?",s);}jdbc.update("DELETE dbo.Movie WHERE MovieID=?",movie);jdbc.update("DELETE dbo.FoodProduct WHERE FoodProductID=?",food);jdbc.update("DELETE dbo.AuthSession WHERE AccountID IN (?,?)",admin,customer);jdbc.update("DELETE dbo.Account WHERE AccountID IN (?,?)",admin,customer);
    }
    @Test void moneyTracksActualReceiptsAndRefundDatesWithoutDuplicatingSales()throws Exception {
        var at=Instant.parse("2030-11-09T12:00:00Z");long b=order(show,"CANCELLED",at,2,true,180000,130000);payment(b,"FAILED",null,310000);payment(b,"PENDING",null,310000);payment(b,"UNKNOWN",null,310000);
        long extra=payment(b,"SUCCEEDED",at.plusSeconds(2),310000);long late=booking(show,"EXPIRED",null,BigDecimal.valueOf(100000));long p=payment(late,"SUCCEEDED",at.plusSeconds(3),100000);
        refund(confirming(b),"CUSTOMER_CANCEL","SUCCEEDED",Instant.parse("2030-11-10T00:00:00Z"),310000);refund(extra,"EXCESS_PAYMENT","SUCCEEDED",Instant.parse("2030-11-10T00:00:01Z"),310000);refund(p,"LATE_PAYMENT","PENDING",null,100000);
        var yesterday=report(DAY.minusDays(1),DAY.minusDays(1));assertThat(yesterday.cash().totals().get("collected")).isEqualByComparingTo("720000");assertThat(yesterday.cash().totals().get("refunded")).isZero();assertThat(yesterday.cash().totals().get("ticketSales")).isEqualByComparingTo("180000");assertThat(yesterday.cash().totals().get("foodSales")).isEqualByComparingTo("130000");assertThat(yesterday.cash().totals().get("otherReceipts")).isEqualByComparingTo("410000");
        var today=report(DAY,DAY);assertThat(today.cash().totals().get("net")).isEqualByComparingTo("-620000");assertThat(today.cash().totals().get("otherRefunds")).isEqualByComparingTo("310000");assertThat(decimal(today.operations().get("outstandingAmount"))).isGreaterThanOrEqualTo(BigDecimal.valueOf(100000));
        assertThat(yesterday.movies().items()).hasSize(1);var movieRow=yesterday.movies().items().getFirst();assertThat(decimal(movieRow.get("tickets"))).isEqualByComparingTo("1");assertThat(decimal(movieRow.get("places"))).isEqualByComparingTo("2");assertThat(decimal(movieRow.get("voidTickets"))).isEqualByComparingTo("1");
        var f=yesterday.foods().items().getFirst();assertThat(decimal(f.get("quantity"))).isEqualByComparingTo("3");assertThat(decimal(f.get("amount"))).isEqualByComparingTo("130000");assertThat(decimal(f.get("cancelledAmount"))).isEqualByComparingTo("130000");assertThat(decimal(f.get("nameVariants"))).isEqualByComparingTo("2");jdbc.update("UPDATE dbo.FoodProduct SET CurrentPrice=999999,Name=N'Đã đổi' WHERE FoodProductID=?",food);assertThat(report(DAY.minusDays(1),DAY.minusDays(1)).foods().items().getFirst().get("amount")).isEqualTo(f.get("amount"));
        liveBrowser();
    }
    @Test void occupancyIsWeightedAndSeparatesCancelledLegacyAndOldGenerations(){
        long a=order(show,"CONFIRMED",ASOF.minusSeconds(1800),2,true,180000,0);long second=show("2030-11-10T04:00:00Z",8,"OPEN");order(second,"CONFIRMED",ASOF.minusSeconds(1700),3,false,240000,0);show("2030-11-10T08:00:00Z",null,"OPEN");show("2030-11-10T10:00:00Z",100,"CANCELLED");
        jdbc.update("INSERT dbo.BookingSeat(BookingID,ShowtimeID,ShowtimeSeatID,SeatCodeSnapshot,SeatTypeNameSnapshot,UnitPriceSnapshot,HoldGeneration) SELECT TOP(1) ?,ShowtimeID,ShowtimeSeatID,SeatCodeSnapshot,N'VIP',100000,1 FROM dbo.ShowtimeSeat WHERE ShowtimeID=? AND ShowtimeSeatID NOT IN (SELECT ShowtimeSeatID FROM dbo.BookingSeat WHERE BookingID=?)",a,show,a);
        var r=report(DAY,DAY);assertThat(decimal(r.shows().summary().get("knownCapacity"))).isEqualByComparingTo("12");assertThat(decimal(r.shows().summary().get("knownSold"))).isEqualByComparingTo("5");assertThat(decimal(r.shows().summary().get("occupancy"))).isEqualByComparingTo("41.67");assertThat(decimal(r.shows().summary().get("missingCapacity"))).isEqualByComparingTo("1");assertThat(decimal(r.shows().summary().get("cancelledShows"))).isEqualByComparingTo("1");
        var overview=reports.overview(actor,"all",0);assertThat(overview.operations().get("collected")).isEqualTo(r.operations().get("collected"));assertThat(overview.week().rows().getLast().get("collected")).isEqualTo(r.cash().totals().get("collected"));assertThat(overview.reviews()).hasSizeLessThanOrEqualTo(5);assertThat(overview.bookings()).hasSizeLessThanOrEqualTo(5);
    }

    @Test void adminConfirmationUpdatesRefundTotalsExactlyOnce() throws Exception {
        long booking = order(show,"CANCELLED",ASOF.minusSeconds(1800),2,false,180000,0);
        refund(confirming(booking),"CUSTOMER_CANCEL","UNKNOWN",null,180000);
        long refundId = jdbc.queryForObject("SELECT RefundID FROM dbo.Refund WHERE PaymentAttemptID=?",
            Long.class,confirming(booking));
        var before = reports.overview(actor,"all",0);
        var reportBefore = report(DAY,DAY);
        var endpoint = "/api/admin/refunds/" + refundId + "/confirm";
        java.util.function.Supplier<org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> confirmation =
            () -> post(endpoint).header("Authorization",bearer())
                .cookie(new jakarta.servlet.http.Cookie("XSRF-TOKEN","test-csrf"))
                .header("X-XSRF-TOKEN","test-csrf");

        mvc.perform(post(endpoint).header("Authorization",bearer())).andExpect(status().isForbidden());
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",admin);
        mvc.perform(confirmation.get()).andExpect(status().isForbidden());
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",admin);
        jdbc.update("UPDATE dbo.Refund SET ProcessingUntil=? WHERE RefundID=?",utc(ASOF.plusSeconds(10)),refundId);
        mvc.perform(confirmation.get()).andExpect(status().isConflict());
        assertThat(report(DAY,DAY).cash().totals()).isEqualTo(reportBefore.cash().totals());

        clock.current = ASOF.plusSeconds(20);
        mvc.perform(confirmation.get()).andExpect(status().isOk()).andExpect(jsonPath("$.refund.status").value("SUCCEEDED"));
        clock.current = clock.current.plusSeconds(5);
        mvc.perform(confirmation.get()).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT SucceededAt FROM dbo.Refund WHERE RefundID=?",LocalDateTime.class,refundId))
            .isEqualTo(utc(ASOF.plusSeconds(20)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE ActorAccountID=? AND TargetReference=? AND Action='REFUND_MANUALLY_CONFIRMED'",
            Integer.class,admin,Long.toString(refundId))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE BookingID=? AND Kind='REFUND_SUCCEEDED'",
            Integer.class,booking)).isEqualTo(1);
        var after = reports.overview(actor,"all",0);
        assertThat(after.week().totals().get("refunded").subtract(before.week().totals().get("refunded"))).isEqualByComparingTo("180000");
        assertThat(after.week().totals().get("net").subtract(before.week().totals().get("net"))).isEqualByComparingTo("-180000");
        assertThat(decimal(before.operations().get("outstandingAmount")).subtract(decimal(after.operations().get("outstandingAmount"))))
            .isEqualByComparingTo("180000");
        var reportAfter = report(DAY,DAY).cash().totals();
        assertThat(reportAfter.get("refunded").subtract(reportBefore.cash().totals().get("refunded"))).isEqualByComparingTo("180000");
        assertThat(reportAfter.get("net").subtract(reportBefore.cash().totals().get("net"))).isEqualByComparingTo("-180000");
    }

    @Test void actualCancellationCountsAnOrderAndThreeTicketsForFourPlacesAndReleasesSeats() {
        long upcoming = show("2030-11-10T15:00:00Z", 4, "OPEN");
        long booking = order(upcoming, "CONFIRMED", ASOF.minusSeconds(900), 4, true, 330000, 120000);
        jdbc.update("""
            UPDATE ss SET Status='SOLD',CurrentBookingSeatID=bs.BookingSeatID
            FROM dbo.ShowtimeSeat ss JOIN dbo.BookingSeat bs ON bs.ShowtimeSeatID=ss.ShowtimeSeatID
            WHERE bs.BookingID=?
            """, booking);
        payment(booking, "FAILED", null, 450000);
        long extra = payment(booking, "SUCCEEDED", ASOF.minusSeconds(300), 450000);
        refund(extra, "EXCESS_PAYMENT", "PENDING", null, 450000);
        var before = reports.overview(actor, "all", 0);
        assertThat(showMetric(before.shows(), upcoming, "sold")).isEqualByComparingTo("4");

        var refund = payments.cancel(customer, booking);
        assertThat(payments.cancel(customer, booking).id()).isEqualTo(refund.id());
        assertThat(refund.status()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.ShowtimeSeat WHERE ShowtimeID=? AND Status='SOLD'", Integer.class, upcoming)).isZero();

        var overview = reports.overview(actor, "all", 0);
        var report = report(DAY, DAY);
        var expected = Map.of("confirmedOrders", 1L, "issuedTickets", 3L, "issuedPlaces", 4L,
            "cancelledOrders", 1L, "voidedTickets", 3L, "voidedPlaces", 4L);
        assertThat(report.ticketActivity().totals()).isEqualTo(expected);
        for (var entry : expected.entrySet()) {
            long delta = entry.getKey().startsWith("voided") || entry.getKey().equals("cancelledOrders") ? entry.getValue() : 0;
            assertThat(overview.ticketActivity().totals().get(entry.getKey()) - before.ticketActivity().totals().get(entry.getKey())).isEqualTo(delta);
        }
        assertThat(overview.ticketActivity().totals().get("issuedTickets")).isEqualTo(decimal(overview.operations().get("issuedTickets")).longValueExact());
        assertThat(showMetric(overview.shows(), upcoming, "sold")).isZero();
        assertThat(showMetric(report.shows(), upcoming, "sold")).isZero();
        assertThat(overview.shows().summary().get("cancelledShows")).isEqualTo(before.shows().summary().get("cancelledShows"));
        assertThat(overview.operations().get("collected")).isEqualTo(before.operations().get("collected"));
        assertThat(overview.week().totals().get("net")).isEqualByComparingTo(before.week().totals().get("net"));
        assertThat(report.shows().summary().get("cancelledShows")).isEqualTo(0);
        assertActivityExport("sales", DAY, DAY, DAY, 1, 3, 4, 1, 3, 4);
        assertActivityExport("shows", DAY, DAY, DAY, 1, 3, 4, 1, 3, 4);
    }

    @Test void issuedAndCancelledOnOppositeVietnamDatesUseIndependentEvents() {
        long upcoming = show("2030-11-10T15:00:00Z", 4, "OPEN");
        Instant issued = Instant.parse("2030-11-09T16:59:59.997Z");
        long booking = order(upcoming, "CONFIRMED", issued, 2, false, 160000, 0);
        // This older VOID is visible in the sales cohort but has no matching cancellation timestamp.
        jdbc.update("""
            UPDATE dbo.Ticket SET Status='VOID',VoidedAt=?
            WHERE BookingSeatID=(SELECT MIN(BookingSeatID) FROM dbo.BookingSeat WHERE BookingID=?)
            """, utc(issued.plusMillis(1)), booking);
        booking(upcoming, "EXPIRED", null, BigDecimal.ZERO);
        booking(upcoming, "CANCELLED", null, BigDecimal.ZERO);
        clock.current = Instant.parse("2030-11-09T17:00:00Z");
        payments.cancel(customer, booking);
        long cancelledShow = show("2030-11-10T18:00:00Z", 4, "DRAFT");
        var scheduled = showtimes.list(DAY.plusDays(1), movie, room, null, false).stream()
            .filter(item -> Long.toString(cancelledShow).equals(item.id())).findFirst().orElseThrow();
        showtimes.cancel(cancelledShow, new Showtimes.Action(scheduled.version(), "Kiểm thử hủy suất"));

        LocalDate yesterday = DAY.minusDays(1);
        var report = report(yesterday, DAY);
        assertThat(report.ticketActivity().rows()).hasSize(2);
        assertThat(report.ticketActivity().rows().getFirst()).containsEntry("period", yesterday.toString())
            .containsEntry("issuedTickets", 2L).containsEntry("cancelledOrders", 0L).containsEntry("voidedTickets", 0L);
        assertThat(report.ticketActivity().rows().getLast()).containsEntry("period", DAY.toString())
            .containsEntry("issuedTickets", 0L).containsEntry("cancelledOrders", 1L).containsEntry("voidedTickets", 1L);
        assertThat(report(DAY, DAY).movies().items()).isEmpty();
        assertThat(report(DAY, DAY).ticketActivity().totals()).containsEntry("cancelledOrders", 1L);
        var monthly = reports.report(actor, yesterday, DAY, "month", movie, room, 0, 20);
        assertThat(monthly.ticketActivity().rows()).singleElement().satisfies(row -> assertThat(row)
            .containsEntry("period", "2030-11").containsEntry("issuedTickets", 2L).containsEntry("voidedTickets", 1L));
        assertThat(report.shows().summary().get("cancelledShows")).isEqualTo(0);
        var nextDay = report(DAY.plusDays(1), DAY.plusDays(1));
        assertThat(nextDay.shows().summary().get("cancelledShows")).isEqualTo(1);
        assertThat(nextDay.ticketActivity().totals()).containsEntry("cancelledOrders", 0L);
        assertThat(reports.report(actor, yesterday, DAY, "day", movie, Long.MAX_VALUE, 0, 20).ticketActivity().rows()).isEmpty();
        assertThat(reports.report(actor, yesterday, DAY, "day", Long.MAX_VALUE, room, 0, 20).ticketActivity().rows()).isEmpty();
        assertActivityExport("sales", yesterday, DAY, yesterday, 1, 2, 2, 0, 0, 0);
        assertActivityExport("shows", yesterday, DAY, DAY, 0, 0, 0, 1, 1, 1);
        assertThat(unzip(reports.export(actor, DAY.plusDays(1), DAY.plusDays(1), "day", movie, room, "movies", "shows"))
            .get("xl/worksheets/sheet1.xml")).contains("Suất hủy theo ngày bắt đầu: 1");
    }

    private static BigDecimal showMetric(ReportStore.Shows shows, long id, String key) {
        return decimal(shows.items().stream().filter(row -> Long.toString(id).equals(row.get("id")))
            .findFirst().orElseThrow().get(key));
    }

    private void assertActivityExport(String view, LocalDate from, LocalDate to, LocalDate day, long... counts) {
        var xml = unzip(reports.export(actor, from, to, "day", movie, room, "movies", view)).get("xl/worksheets/sheet1.xml");
        assertThat(xml).contains("Hoạt động đơn và vé theo kỳ", "Đơn hủy", "Vé vô hiệu do hủy", "Chỗ vô hiệu do hủy");
        long serial = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), day);
        var cells = new StringBuilder("<c s=\"2\"><v>").append(serial).append(".0000000000</v></c>");
        for (long count : counts) cells.append("<c s=\"0\"><v>").append(count).append("</v></c>");
        assertThat(xml).contains(cells.append("</row>").toString());
    }
    String bearer(){return "Bearer "+encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(),org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(admin)).claim("family",session.family.toString()).issuedAt(clock.instant()).expiresAt(clock.instant().plusSeconds(300)).build())).getTokenValue();}
    @Test void dateBoundsAuthorizationAndPaginationMatchExports()throws Exception {
        order(show,"CONFIRMED",Instant.parse("2030-11-09T17:00:00Z"),1,false,80000,0);assertThat(report(DAY.minusDays(1),DAY.minusDays(1)).movies().total()).isZero();assertThat(report(DAY,DAY).movies().total()).isEqualTo(1);
        assertThatThrownBy(()->reports.report(actor,DAY.minusDays(366),DAY,"day",null,null,0,20)).isInstanceOf(Movies.Failure.class);
        mvc.perform(get("/api/admin/reports")).andExpect(status().isUnauthorized());mvc.perform(get("/api/admin/reports/export")).andExpect(status().isUnauthorized());mvc.perform(get("/api/admin/reports").header("Authorization",bearer()).param("from",DAY.toString()).param("to",DAY.toString())).andExpect(status().isOk());
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",admin);mvc.perform(get("/api/admin/reports/export").header("Authorization",bearer())).andExpect(status().isForbidden());jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",admin);
        var rows=reports.entries(actor,DAY,DAY,"payments","",0,1);assertThat(rows.items()).hasSize(1);assertThat(rows.total()).isEqualTo(1);
        byte[] file=reports.export(actor,DAY,DAY,"day",movie,room,"movies","sales");var zip=unzip(file);assertThat(zip).containsKeys("xl/styles.xml","xl/worksheets/sheet1.xml","[Content_Types].xml");assertThat(zip.get("xl/worksheets/sheet1.xml")).contains("80000","Asia/Ho_Chi_Minh").doesNotContain("<f>","@example.test");
    }
    @Test void vietnamMonthEndUsesExclusiveNextMidnightAndIndependentRefundDate(){
        jdbc.update("UPDATE dbo.AuthSession SET ExpiresAt='2030-12-03T12:00:00' WHERE AccountID=?",admin);
        clock.current=Instant.parse("2030-12-02T12:00:00Z");
        long b=booking(show,"EXPIRED",null,BigDecimal.valueOf(80000));
        long first=payment(b,"SUCCEEDED",Instant.parse("2030-11-30T16:59:59.999Z"),80000);
        payment(b,"SUCCEEDED",Instant.parse("2030-11-30T17:00:00Z"),80000);
        refund(first,"LATE_PAYMENT","SUCCEEDED",Instant.parse("2030-11-30T17:00:00Z"),80000);
        var november=reports.report(actor,LocalDate.of(2030,11,1),LocalDate.of(2030,11,30),"month",movie,room,0,20);
        assertThat(november.cash().rows()).hasSize(1);
        assertThat(november.cash().totals().get("collected")).isEqualByComparingTo("80000");
        assertThat(november.cash().totals().get("refunded")).isZero();
        var december=report(LocalDate.of(2030,12,1),LocalDate.of(2030,12,1));
        assertThat(december.cash().totals().get("collected")).isEqualByComparingTo("80000");
        assertThat(december.cash().totals().get("refunded")).isEqualByComparingTo("80000");
    }
    @Test void workbookUsesNumericCellsAndLiteralFormulaSafeStrings(){var zip=unzip(ReportWorkbook.write(List.of("Theo Việt Nam"),List.of("Tên","Giá","Ngày"),List.of("name","amount","startAt"),List.of(Map.of("name","\t=HYPERLINK(\"evil\")","amount",new BigDecimal("-125000.00"),"startAt","2030-11-09T17:00:00Z"))));assertThat(zip.get("xl/worksheets/sheet1.xml")).contains("<v>-125000.00</v>","t=\"inlineStr\"","'=HYPERLINK","s=\"2\"").doesNotContain("<f>");}
    @Autowired com.ngtoan.cinema.application.rooms.Rooms rooms;
    @Test void capacityIsCapturedForNewOpenShowsAndInvalidatedByMaintenanceOnlyForUnfinishedShows(){
        long future=show("2030-11-11T01:30:00Z",null,"DRAFT");var row=showtimes.list(DAY.plusDays(1),movie,room,null,false).getFirst();showtimes.open(future,new Showtimes.Action(row.version(),null));
        assertThat(jdbc.queryForObject("SELECT SalesCapacitySnapshot FROM dbo.Showtime WHERE ShowtimeID=?",Integer.class,future)).isPositive();
        long seat=jdbc.queryForObject("SELECT TOP(1) s.SeatID FROM dbo.Seat s JOIN dbo.SeatType t ON t.SeatTypeID=s.SeatTypeID WHERE s.RoomID=? AND s.Status='ACTIVE' AND t.Name<>N'Đôi' ORDER BY s.SeatID",Long.class,room);
        long auditBefore=jdbc.queryForObject("SELECT COALESCE(MAX(AuditRecordID),0) FROM dbo.AuditRecord",Long.class);
        try{rooms.changeSeat(room,seat,true,false);assertThat(jdbc.queryForObject("SELECT SalesCapacitySnapshot FROM dbo.Showtime WHERE ShowtimeID=?",Integer.class,future)).isNull();assertThat(jdbc.queryForObject("SELECT SalesCapacitySnapshot FROM dbo.Showtime WHERE ShowtimeID=?",Integer.class,show)).isEqualTo(4);}
        finally{rooms.changeSeat(room,seat,false,true);jdbc.update("DELETE dbo.AuditRecord WHERE TargetType='Seat' AND TargetReference=? AND AuditRecordID>?",Long.toString(seat),auditBefore);}
    }
    @Test void exportIncludesAllProductGroupsRatherThanOnlyCurrentPage()throws Exception {
        long b=order(show,"CONFIRMED",ASOF.minusSeconds(1800),1,false,80000,0);var products=new ArrayList<Long>();
        try{for(int n=0;n<21;n++){long p=jdbc.queryForObject("INSERT dbo.FoodProduct(Name,Category,CurrentPrice,Status) OUTPUT inserted.FoodProductID VALUES(?,'DRINK',999999,'AVAILABLE')",Long.class,prefix+n);products.add(p);jdbc.update("INSERT dbo.BookingFood(BookingID,FoodProductID,ProductNameSnapshot,Quantity,UnitPriceSnapshot) VALUES(?,?,?,1,50000)",b,p,"Item-"+n);}
            var first=report(DAY,DAY);var second=reports.report(actor,DAY,DAY,"day",movie,room,1,20);assertThat(first.foods().total()).isEqualTo(21);assertThat(first.foods().items()).hasSize(20);assertThat(second.foods().items()).hasSize(1);assertThat(first.foods().totals().get("amount")).isEqualByComparingTo("1050000");
            var xml=unzip(reports.export(actor,DAY,DAY,"day",movie,room,"foods","sales")).get("xl/worksheets/sheet1.xml");for(int n=0;n<21;n++)assertThat(xml).contains("Item-"+n+"</t>");
            var root=System.getenv("CINEMA_REPORTS_QA_DIR");if(root!=null){java.nio.file.Files.createDirectories(java.nio.file.Path.of(root));java.nio.file.Files.write(java.nio.file.Path.of(root,"reports-foods.xlsx"),reports.export(actor,DAY,DAY,"day",movie,room,"foods","sales"));}
        }finally{jdbc.update("DELETE dbo.BookingFood WHERE BookingID=?",b);for(long p:products)jdbc.update("DELETE dbo.FoodProduct WHERE FoodProductID=?",p);}
    }
    static Map<String,String> unzip(byte[] data){try(var z=new ZipInputStream(new ByteArrayInputStream(data))){var files=new HashMap<String,String>();for(ZipEntry e;(e=z.getNextEntry())!=null;)files.put(e.getName(),new String(z.readAllBytes(),StandardCharsets.UTF_8));return files;}catch(IOException e){throw new RuntimeException(e);}}
    private void liveBrowser()throws Exception {if(!"true".equals(System.getenv("CINEMA_REPORTS_BROWSER")))return;var builder=new ProcessBuilder("node","--test","tests/reports-live.mjs").directory(java.nio.file.Path.of("../frontend").toFile()).redirectErrorStream(true);builder.environment().put("CINEMA_REPORTS_API","http://127.0.0.1:"+port);builder.environment().put("CINEMA_REPORTS_TOKEN",bearer().substring(7));builder.environment().put("CINEMA_REPORTS_ACCOUNT",Long.toString(admin));builder.environment().put("CINEMA_REPORTS_FAMILY",session.family.toString());var process=builder.start();var output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);assertThat(process.waitFor(120,java.util.concurrent.TimeUnit.SECONDS)).isTrue();assertThat(process.exitValue()).as(output).isZero();}
}
