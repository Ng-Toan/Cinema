package com.ngtoan.cinema.application.booking;

import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.showtimes.ShowtimeStore;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional
public class SeatHolds {
    public record Changed(long showtime) {}
    public record Position(String id, String code, String row, int number, int places, String type, BigDecimal price, String status) {}
    public record Order(String id, Instant expiresAt, int generation, String status, BigDecimal total, List<String> seats, boolean paymentLocked) {}
    public record Snapshot(String title, String room, Instant startAt, Instant closesAt, Instant serverNow,
                           boolean open, List<Position> seats, Order order, String version) {}
    public record Request(List<String> seats, Integer generation, String showVersion) {
        public Request(List<String> seats, Integer generation) { this(seats, generation, null); }
    }
    private final SeatHoldStore store;
    private final ShowtimeStore schedule;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public SeatHolds(SeatHoldStore store, ShowtimeStore schedule, Clock clock, ApplicationEventPublisher events) {
        this.store = store;
        this.schedule = schedule;
        this.clock = clock;
        this.events = events;
    }

    public Snapshot snapshot(long owner, long showId) {
        schedule.lockSchedule();
        var show = requireShow(showId);
        var now = now();
        var close = show.start().minusMinutes(15);
        var own = store.active(owner, showId, now);
        if (!show.open() && own == null) throw missing();
        if (close.isAfter(now)) initialize(showId);
        expire(now, showId);
        var seats = store.seats(showId).stream().map(seat -> new Position(Long.toString(seat.id()), seat.code(),
            seat.row(), seat.number(), seat.second() == null ? 1 : 2, seat.type(), seat.price(), seat.status())).toList();
        return new Snapshot(show.title(), show.room(), instant(show.start()), instant(close), instant(now),
            show.open() && close.isAfter(now), seats, view(own), show.version());
    }

    public Order save(long owner, long showId, Long booking, UUID key, Request request) {
        schedule.lockSchedule();
        var ids = ids(request);
        var hash = hash("save:" + showId + ":" + booking + ":" + request.generation() + ":" + request.showVersion() + ":" + ids);
        var repeated = retry(owner, key, hash);
        if (repeated != null) return view(repeated);
        var now = now();
        var hold = booking == null ? store.active(owner, showId, now) : owned(owner, booking);
        if (booking == null && hold != null) {
            store.remember(owner, key, hash, hold.id());
            return view(hold);
        }
        var show = requireShow(showId);
        if (booking == null && request.showVersion() != null && !request.showVersion().equals(show.version()))
            throw conflict("showtime_changed", "Suất đã thay đổi. Vui lòng xem lại thông tin trước khi đặt.");
        var closes = show.start().minusMinutes(15);
        if (!show.open() || !closes.isAfter(now)) throw conflict("sales_closed", "Suất đã đóng bán.");
        if (hold != null) {
            if (hold.show() != showId) throw missing();
            checkMutable(hold, request.generation(), now);
        }
        initialize(showId);
        expire(now, showId);
        var seats = store.seats(showId).stream().filter(seat -> ids.contains(seat.id())).toList();
        if (seats.size() != ids.size() || seats.stream().mapToInt(seat -> seat.second() == null ? 1 : 2).sum() > 8)
            throw invalid("Chọn từ 1 đến 8 chỗ hợp lệ, mỗi Couple tính hai chỗ.");
        for (var seat : seats) {
            if (!"AVAILABLE".equals(seat.status()) &&
                !(hold != null && "HELD".equals(seat.status()) && Objects.equals(seat.holder(), hold.id())))
                throw conflict("seat_unavailable", "Có ghế vừa được giữ hoặc không khả dụng. Vui lòng chọn lại.");
        }
        BigDecimal total = seats.stream().map(SeatHoldStore.Seat::price).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (hold == null) {
            var expiry = now.plusMinutes(5);
            hold = store.hold(store.create(owner, showId, total, now, expiry.isBefore(closes) ? expiry : closes));
        } else {
            store.replace(hold, total);
            hold = store.hold(hold.id());
        }
        for (var seat : seats) store.reserve(hold, seat);
        store.remember(owner, key, hash, hold.id());
        changed(showId);
        return view(hold);
    }

    public Order change(long owner, long booking, UUID key, Request request) {
        return save(owner, owned(owner, booking).show(), booking, key, request);
    }

    public Order release(long owner, long booking, UUID key, Integer generation) {
        schedule.lockSchedule();
        byte[] hash = hash("release:" + booking + ":" + generation);
        var repeated = retry(owner, key, hash);
        if (repeated != null) return view(repeated);
        var hold = owned(owner, booking);
        var now = now();
        checkMutable(hold, generation, now);
        store.finish(hold, false, now);
        store.remember(owner, key, hash, booking);
        changed(hold.show());
        return view(store.hold(booking));
    }

    public Order detail(long owner, long booking) {
        schedule.lockSchedule();
        return view(owned(owner, booking));
    }

    @Scheduled(fixedDelay = 10000)
    public void expire() {
        schedule.lockSchedule();
        var now = now();
        expire(now, null);
    }

    private void expire(LocalDateTime now, Long show) {
        for (var hold : store.expired(now, show)) {
            store.finish(hold, true, now);
            changed(hold.show());
        }
    }

    @Scheduled(fixedDelay = 60000)
    public void backfillPrices() {
        schedule.lockSchedule();
        store.prices(null, now());
    }

    private void initialize(long showId) {
        store.prices(showId, null);
        store.inventory(showId);
    }

    private SeatHoldStore.Show requireShow(long show) {
        var found = store.show(show);
        if (found == null) throw missing();
        return found;
    }

    private SeatHoldStore.Hold owned(long owner, long booking) {
        var hold = store.hold(booking);
        if (hold == null || hold.owner() != owner) throw missing();
        return hold;
    }

    private void checkMutable(SeatHoldStore.Hold hold, Integer generation, LocalDateTime now) {
        if (!"PENDING_PAYMENT".equals(hold.status()) || !hold.expiry().isAfter(now))
            throw conflict("hold_expired", "Lượt giữ ghế không còn hiệu lực.");
        if (!Objects.equals(generation, hold.generation()))
            throw conflict("hold_changed", "Đơn đã thay đổi ở một phiên khác. Vui lòng tải lại.");
        if (store.paymentStarted(hold.id())) throw conflict("payment_started", "Đơn đã bắt đầu thanh toán.");
    }

    private SeatHoldStore.Hold retry(long owner, UUID key, byte[] hash) {
        var previous = store.retry(owner, key);
        if (previous == null) return null;
        if (!MessageDigest.isEqual(previous.hash(), hash))
            throw conflict("idempotency_conflict", "Mã yêu cầu đã được dùng cho nội dung khác.");
        return owned(owner, previous.booking());
    }

    private Order view(SeatHoldStore.Hold hold) {
        return hold == null ? null : new Order(Long.toString(hold.id()), instant(hold.expiry()), hold.generation(),
            hold.status(), hold.total(), store.selection(hold.id()).stream().map(Object::toString).toList(), store.paymentStarted(hold.id()));
    }

    private static List<Long> ids(Request request) {
        if (request.seats() == null || request.seats().isEmpty() || request.seats().size() > 8)
            throw invalid("Chọn từ 1 đến 8 chỗ.");
        try {
            var ids = request.seats().stream().map(Long::parseLong).sorted().toList();
            if (ids.getFirst() <= 0 || new HashSet<>(ids).size() != ids.size()) throw invalid("Danh sách ghế không hợp lệ.");
            return ids;
        } catch (NumberFormatException e) { throw invalid("Mã ghế không hợp lệ."); }
    }

    private static byte[] hash(String request) {
        try { return MessageDigest.getInstance("SHA-256").digest(request.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS); }
    private static Instant instant(LocalDateTime value) { return value.toInstant(ZoneOffset.UTC); }
    private void changed(long show) { events.publishEvent(new Changed(show)); }
    private static Movies.Failure missing() { return new Movies.Failure(404, "not_found", "Không tìm thấy suất hoặc đơn."); }
    private static Movies.Failure invalid(String text) { return new Movies.Failure(400, "invalid_seats", text); }
    private static Movies.Failure conflict(String code, String text) { return new Movies.Failure(409, code, text); }
}
