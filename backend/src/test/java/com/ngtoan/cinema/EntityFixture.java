package com.ngtoan.cinema;

import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Real SQL fixtures only, always enclosed in a rollback transaction by callers. */
final class EntityFixture {
    final Map<Class<?>, Object> entities = new LinkedHashMap<>();
    final EntityManager em;
    final LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
    final String suffix = UUID.randomUUID().toString();
    final byte[] hash = new byte[32];

    EntityFixture(EntityManager em) { this.em = em; Arrays.fill(hash, (byte) 0xA5); }
    <T> T save(T entity) {
        em.persist(entity);
        em.flush();
        em.refresh(entity);
        entities.put(entity.getClass(), entity);
        return entity;
    }
    @SuppressWarnings("unchecked")
    <T> T get(Class<T> type) { return (T) entities.get(type); }

    void createAll() {
        var account = save(Account.builder().fullName("Nguyễn Thị Ánh " + suffix)
                .email(suffix + "@example.test").normalizedEmail(suffix + "@example.test")
                .phone("0900000000").role(AccountRole.CUSTOMER).status(AccountStatus.ACTIVE)
                .passwordHash("fixture-hash-not-a-real-credential").googleSubject(suffix).emailVerified(true).build());
        account.setDateOfBirth(java.time.LocalDate.of(2000,2,29));
        var registration=new RegistrationChallenge();
        registration.setChallengeId(UUID.randomUUID());registration.setNormalizedEmail(suffix+"@example.test");
        registration.setClientIp("127.0.0.1");registration.setCodeHash(hash);registration.setStatus("ACTIVE");
        registration.setExpiresAt(now.plusMinutes(5));registration.setResendAt(now.plusMinutes(1));
        registration.setCreatedAt(now);registration.setUpdatedAt(now);save(registration);em.refresh(account);
        var reset=new PasswordResetChallenge();reset.setChallengeId(UUID.randomUUID());reset.setAccountId(account.getAccountId());
        reset.setNormalizedEmail(suffix+"@example.test");reset.setClientIp("127.0.0.1");reset.setCodeHash(hash);reset.setStatus("ACTIVE");
        reset.setCreatedAt(now);reset.setExpiresAt(now.plusMinutes(5));reset.setResendAt(now.plusMinutes(1));save(reset);
        var room = save(Room.builder().name("Phòng " + suffix).status(RoomStatus.ACTIVE).build());
        var type = save(SeatType.builder().name("Ghế " + suffix).build());
        var seat = save(Seat.builder().roomId(room.getRoomId()).seatTypeId(type.getSeatTypeId())
                .seatCode("A1").rowLabel("A").seatNumber(1).status(SeatStatus.ACTIVE).build());
        var genre = save(Genre.builder().name("Thể loại " + suffix).build());
        save(new MovieAsset(UUID.randomUUID().toString(),account.getAccountId(),now));
        var movie = save(Movie.builder().title("Điện ảnh Việt Nam").description("Mô tả tiếng Việt")
                .durationMinutes(120).ageRating("T13").posterUrl("https://example.test/poster")
                .status(MovieStatus.PUBLISHED).build());
        save(MovieGenre.builder().movieId(movie.getMovieId()).genreId(genre.getGenreId()).build());
        var showtime = save(Showtime.builder().movieId(movie.getMovieId()).roomId(room.getRoomId())
                .startAt(now.plusDays(2)).endAt(now.plusDays(2).plusHours(2)).cleanupMinutes(15)
                .status(ShowtimeStatus.OPEN).build());
        save(ShowtimePrice.builder().showtimeId(showtime.getShowtimeId()).seatTypeId(type.getSeatTypeId())
                .unitPrice(new BigDecimal("95000.25")).build());
        var showtimeSeat = save(ShowtimeSeat.builder().showtimeId(showtime.getShowtimeId())
                .seatId(seat.getSeatId()).roomId(room.getRoomId()).seatTypeId(type.getSeatTypeId())
                .seatCodeSnapshot("A1").status(ShowtimeSeatStatus.AVAILABLE).build());
        var booking = save(Booking.builder().bookingCode(UUID.randomUUID()).accountId(account.getAccountId())
                .showtimeId(showtime.getShowtimeId()).totalAmount(new BigDecimal("105000.75"))
                .currency(Currency.VND).status(BookingStatus.PENDING_PAYMENT)
                .holdExpiresAt(now.plusHours(1)).holdGeneration(1).cancelReason("Lý do mẫu").build());
        var bookingSeat = save(BookingSeat.builder().bookingId(booking.getBookingId())
                .showtimeId(showtime.getShowtimeId()).showtimeSeatId(showtimeSeat.getShowtimeSeatId())
                .seatCodeSnapshot("A1").seatTypeNameSnapshot(type.getName())
                .unitPriceSnapshot(new BigDecimal("95000.25")).holdGeneration(1).build());
        var food = save(FoodProduct.builder().name("Bắp rang").description("Phần lớn")
                .imageUrl("https://example.test/food").currentPrice(new BigDecimal("5000.25"))
                .status(FoodProductStatus.AVAILABLE).build());
        save(BookingFood.builder().bookingId(booking.getBookingId()).foodProductId(food.getFoodProductId())
                .productNameSnapshot(food.getName()).quantity(2).unitPriceSnapshot(food.getCurrentPrice()).build());
        save(Ticket.builder().bookingSeatId(bookingSeat.getBookingSeatId()).ticketCode(UUID.randomUUID())
                .status(TicketStatus.VALID).issuedAt(now).build());
        var payment = save(PaymentAttempt.builder().bookingId(booking.getBookingId()).provider("VNPAY")
                .merchantReference(UUID.randomUUID()).providerReference(suffix).amount(booking.getTotalAmount())
                .currency(Currency.VND).status(PaymentStatus.SUCCEEDED)
                .succeededAt(now).lastCheckedAt(now).nextCheckAt(now.plusHours(1)).build());
        var refund = save(Refund.builder().paymentAttemptId(payment.getPaymentAttemptId())
                .refundCode(UUID.randomUUID()).reason(RefundReason.CUSTOMER_CANCEL)
                .amount(new BigDecimal("10000.00")).currency(Currency.VND)
                .status(RefundStatus.PENDING).nextCheckAt(now.plusHours(1)).build());
        save(RefundAttempt.builder().refundId(refund.getRefundId()).attemptNumber(1)
                .providerReference(suffix).result(RefundAttemptResult.PENDING)
                .requestedAt(now).responseCode("fixture").build());
        save(ProcessedEvent.builder().provider("VNPAY").eventId(suffix).payloadHash(hash).processedAt(now).build());
        save(Review.builder().accountId(account.getAccountId()).movieId(movie.getMovieId())
                .rating((short) 5).comment("Phim rất hay").status(ReviewStatus.VISIBLE)
                .moderationReason("Nội dung hợp lệ").build());
        save(NewsArticle.builder().title("Tin điện ảnh").content("Nội dung tiếng Việt đầy đủ")
                .imageUrl("https://example.test/news").status(NewsArticleStatus.PUBLISHED).publishedAt(now).build());
        save(Notification.builder().accountId(account.getAccountId()).bookingId(booking.getBookingId())
                .sourceEventId(UUID.randomUUID()).kind("BOOKING_UPDATE").content("Thông báo đặt vé").readAt(now).build());
        save(OtpChallenge.builder().accountId(account.getAccountId()).purpose(OtpChallengePurpose.VERIFY_EMAIL)
                .codeHash(hash).expiresAt(now.plusHours(1)).failedAttempts(0).status(OtpChallengeStatus.ACTIVE).build());
        save(AuthSession.builder().accountId(account.getAccountId()).tokenFamilyId(UUID.randomUUID())
                .refreshTokenHash(hash).status(AuthSessionStatus.ACTIVE).expiresAt(now.plusDays(1))
                .revokeReason("Lý do mẫu").build());
        save(IdempotencyRequest.builder().accountId(account.getAccountId()).operation("BOOKING_CREATE")
                .requestKey(UUID.randomUUID()).requestHash(hash).bookingId(booking.getBookingId())
                .responseJson("{\"message\":\"Đã nhận\"}").build());
        save(OutboxEvent.builder().eventId(UUID.randomUUID()).eventType("BOOKING_CREATED")
                .aggregateType("Booking").aggregateReference(booking.getBookingCode().toString())
                .payload("{\"message\":\"Đặt vé\"}").status(OutboxEventStatus.PENDING)
                .attemptCount(0).availableAt(now).leaseUntil(now.plusMinutes(1)).leaseToken(UUID.randomUUID()).build());
        save(AuditRecord.builder().actorAccountId(account.getAccountId()).action("FIXTURE")
                .targetType("Booking").targetReference(booking.getBookingCode().toString())
                .reason("Kiểm tra mapping").traceCode(suffix).occurredAt(now).build());
    }
}
