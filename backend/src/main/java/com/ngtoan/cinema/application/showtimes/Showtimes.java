package com.ngtoan.cinema.application.showtimes;

import com.ngtoan.cinema.application.movies.*;
import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@Transactional
public class Showtimes {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;

    public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final int CLEANUP = 30;
    public record Input(long movieId, long roomId, LocalDateTime start, String version) {}
    public record Action(String version, String reason) {}
    public record View(String id, String movieId, String title, String roomId, String roomName,
                       Instant startAt, Instant endAt, Instant occupiedUntil, ShowtimeStatus status,
                       String version, String reason, boolean canEdit, boolean canOpen) {}
    public record MovieOption(String id, String title, Integer durationMinutes) {}
    public record RoomOption(String id, String name, boolean active) {}
    public record Options(List<MovieOption> movies, List<RoomOption> rooms) {}

    private final ShowtimeStore store;
    private final MovieStore movies;
    private final Clock clock;
    private final com.ngtoan.cinema.application.notifications.Notifications notifications;

    public Showtimes(ShowtimeStore store, MovieStore movies, Clock clock,com.ngtoan.cinema.application.notifications.Notifications notifications) {
        this.store = store;this.notifications=notifications;
        this.movies = movies;
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    @Transactional(readOnly = true)
    public List<View> list(LocalDate date, Long movie, Long room, ShowtimeStatus status, boolean publicOnly) {
        if (date.getYear() < 2 || date.getYear() >= 9999) throw invalid("Ngày chiếu không hợp lệ.");
        LocalDateTime from = utc(date.atStartOfDay());
        return store.list(from, utc(date.plusDays(1).atStartOfDay()), now(), movie, room, status, publicOnly);
    }

    @Transactional(readOnly = true)
    public Options options() {
        return store.options();
    }

    public void save(Long id, Input input) {
        store.lockSchedule();
        Showtime existing = id == null ? null : mutable(id, input.version());
        if (existing != null) checkBookingConflicts(id);
        Movie movie = eligible(input.movieId(), input.roomId());
        if (input.start() == null || input.start().getYear() < 2 || input.start().getYear() >= 9999)
            throw invalid("Giờ bắt đầu không hợp lệ.");
        LocalDateTime start = utc(input.start()).truncatedTo(ChronoUnit.MILLIS);
        checkFuture(start);
        if (input.start().toLocalDate().isBefore(movie.getReleaseDate()))
            throw invalid("Suất chiếu nằm trước ngày khởi chiếu của phim.");
        Duration runtime = existing != null && existing.getMovieId().equals(input.movieId())
            ? Duration.between(existing.getStartAt(), existing.getEndAt())
            : Duration.ofMinutes(movie.getDurationMinutes());
        LocalDateTime end = start.plus(runtime);
        LocalDateTime occupiedUntil = end.plusMinutes(CLEANUP);
        if (occupiedUntil.getYear() > 9999) throw invalid("Giờ kết thúc không hợp lệ.");
        if (store.overlaps(input.roomId(), id, start, occupiedUntil))
            throw conflict("room_overlap", "Phòng đã có suất trùng giờ hoặc chưa đủ thời gian dọn phòng.");
        var auditBefore=existing==null?java.util.Map.<String,String>of():audits.snapshot("Showtime",id);
        Showtime showtime = existing == null ? Showtime.builder().status(ShowtimeStatus.DRAFT).build() : existing;
        if (existing != null) checkFuture(existing.getStartAt());
        checkFuture(start);

        showtime.setMovieId(input.movieId());
        showtime.setRoomId(input.roomId());
        showtime.setStartAt(start);
        showtime.setEndAt(end);
        showtime.setCleanupMinutes(CLEANUP);
        store.save(showtime);
        audits.changed(audits.requester(),id==null?"SHOWTIME_CREATED":"SHOWTIME_UPDATED","Showtime",showtime.getShowtimeId(),auditBefore);
    }

    public void open(long id, Action action) {
        store.lockSchedule();
        Showtime showtime = mutable(id, action.version());
        if (showtime.getStatus() != ShowtimeStatus.DRAFT)
            throw conflict("invalid_state", "Chỉ mở được suất đang lên lịch.");
        eligible(showtime.getMovieId(), showtime.getRoomId());
        checkFuture(showtime.getStartAt());
        var auditBefore=audits.snapshot("Showtime",id);
        showtime.setStatus(ShowtimeStatus.OPEN);
        store.save(showtime);
        audits.changed(audits.requester(),"SHOWTIME_OPENED","Showtime",id,auditBefore);
    }

    public void cancel(long id, Action action) {
        store.lockSchedule();
        Showtime showtime = mutable(id, action.version());
        checkBookingConflicts(id);
        checkFuture(showtime.getStartAt());
        String reason = action.reason() == null ? "" : action.reason().strip();
        if (reason.isEmpty() || reason.length() > 1000)
            throw invalid("Nhập lý do hủy, tối đa 1.000 ký tự.");
        var auditBefore=audits.snapshot("Showtime",id);
        showtime.setCancellationReason(reason);
        showtime.setStatus(ShowtimeStatus.CANCELLED);
        store.save(showtime);
        notifications.showCancelled(id);
        audits.changed(audits.requester(),"SHOWTIME_CANCELLED","Showtime",id,auditBefore);
    }

    private Showtime mutable(long id, String version) {
        Showtime showtime = store.find(id);
        if (showtime == null) throw new Movies.Failure(404, "not_found", "Không tìm thấy suất chiếu.");
        if (!Long.toString(showtime.getVersion()).equals(version))
            throw conflict("showtime_changed", "Suất chiếu đã thay đổi. Vui lòng tải lại danh sách.");
        checkFuture(showtime.getStartAt());
        if (showtime.getStatus() != ShowtimeStatus.DRAFT && showtime.getStatus() != ShowtimeStatus.OPEN)
            throw conflict("invalid_state", "Suất chiếu này chỉ có thể xem.");
        return showtime;
    }

    private Movie eligible(long movieId, long roomId) {
        Movie movie = movies.find(movieId, true);
        if (movie == null || movie.getStatus() != MovieStatus.PUBLISHED)
            throw invalid("Chọn phim đang công bố.");
        if (movie.getReleaseDate() == null || movie.getDurationMinutes() == null || movie.getDurationMinutes() <= 0)
            throw invalid("Phim cần ngày khởi chiếu và thời lượng hợp lệ.");
        Room room = store.room(roomId);
        if (room == null || room.getStatus() != RoomStatus.ACTIVE)
            throw invalid("Chọn phòng đang hoạt động.");
        return movie;
    }

    private void checkFuture(LocalDateTime start) {
        if (!start.isAfter(now())) throw conflict("showtime_started", "Giờ bắt đầu phải ở tương lai.");
    }

    private void checkBookingConflicts(long id) {
        if (store.blocksChanges(id, now())) throw conflict("showtime_in_use", "Suất còn ghế đang giữ, vé đã bán hoặc giao dịch cần xử lý.");
    }

    private static LocalDateTime utc(LocalDateTime local) {
        return local.atZone(VIETNAM).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private static Movies.Failure invalid(String message) {
        return new Movies.Failure(400, "invalid_showtime", message);
    }

    private static Movies.Failure conflict(String code, String message) {
        return new Movies.Failure(409, code, message);
    }
}
