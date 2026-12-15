package com.ngtoan.cinema.application.chat;

import com.ngtoan.cinema.application.food.Foods;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.reviews.Reviews;
import com.ngtoan.cinema.application.showtimes.Showtimes;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Strictly read-only allowlisted functions exposed to Gemini Function Calling. */
@Component
public class CinemaAssistantTools {
    public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_VN = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_VN = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_MOVIES = 12;
    private static final int MAX_SHOWTIMES = 20;
    private static final int MAX_FOODS = 30;

    public record SafeLink(String label, String to) {}

    public static final class LinkCollector {
        private final LinkedHashMap<String, SafeLink> links = new LinkedHashMap<>();

        public void add(String label, String to) {
            if (links.size() >= 4 || label == null || label.isBlank() || to == null) return;
            if (!isAllowedInternalPath(to)) return;
            links.putIfAbsent(to, new SafeLink(label.strip(), to));
        }

        public List<SafeLink> values() {
            return List.copyOf(links.values());
        }

        public static boolean isAllowedInternalPath(String path) {
            return path.equals("/#films")
                    || path.equals("/showtimes")
                    || path.equals("/news")
                    || path.equals("/info/about")
                    || path.equals("/info/guide")
                    || path.equals("/info/policies")
                    || path.equals("/info/contact")
                    || path.matches("/movies/[1-9][0-9]{0,18}")
                    || path.matches("/showtimes\\?date=[0-9]{4}-[0-9]{2}-[0-9]{2}");
        }
    }

    private final Movies movies;
    private final Showtimes showtimes;
    private final Foods foods;
    private final Reviews reviews;
    private final AssistantDataStore dataStore;
    private final Clock clock;
    private final List<AssistantModel.ToolDeclaration> declarations;

    public CinemaAssistantTools(
            Movies movies,
            Showtimes showtimes,
            Foods foods,
            Reviews reviews,
            AssistantDataStore dataStore,
            Clock clock) {
        this.movies = movies;
        this.showtimes = showtimes;
        this.foods = foods;
        this.reviews = reviews;
        this.dataStore = dataStore;
        this.clock = clock;
        this.declarations = buildDeclarations();
    }

    public List<AssistantModel.ToolDeclaration> declarations() {
        return declarations;
    }

    public Map<String, Object> execute(String name, Map<String, Object> args, LinkCollector links) {
        Map<String, Object> safeArgs = args == null ? Map.of() : args;
        return switch (name == null ? "" : name) {
            case "search_movies" -> searchMovies(safeArgs, links);
            case "get_movie_detail" -> getMovieDetail(safeArgs, links);
            case "get_showtimes_and_prices" -> getShowtimesAndPrices(safeArgs, links);
            case "get_food_menu" -> getFoodMenu(links);
            case "get_cinema_info_and_policies" -> getCinemaInfoAndPolicies(safeArgs, links);
            default -> Map.of("error", "unsupported_tool");
        };
    }

    private Map<String, Object> searchMovies(Map<String, Object> args, LinkCollector links) {
        String rawGroup = str(args.get("group"), 16).toLowerCase(Locale.ROOT);
        String group = switch (rawGroup) {
            case "now", "soon" -> rawGroup;
            default -> "";
        };
        String keyword = str(args.get("keyword"), 80);
        String genreInput = str(args.get("genre"), 60);

        List<Movies.GenreView> publicGenres = movies.genres(null, true);
        Long genreId = null;
        if (!genreInput.isEmpty()) {
            String target = genreInput.toLowerCase(Locale.forLanguageTag("vi"));
            var matched = publicGenres.stream()
                    .filter(g -> g.name().toLowerCase(Locale.forLanguageTag("vi")).equals(target))
                    .findFirst()
                    .or(() -> publicGenres.stream()
                            .filter(g -> g.name().toLowerCase(Locale.forLanguageTag("vi")).contains(target))
                            .findFirst());
            if (matched.isEmpty()) {
                return Map.of(
                        "todayVietnam", todayVn().toString(),
                        "totalFound", 0,
                        "movies", List.of(),
                        "availableGenres", publicGenres.stream().map(Movies.GenreView::name).toList());
            }
            genreId = Long.valueOf(matched.get().id());
        }

        Movies.Page page = movies.list(null, new Movies.Query(
                keyword,
                null,
                genreId,
                group,
                0,
                MAX_MOVIES,
                "releaseDate",
                false,
                true));

        List<Map<String, Object>> items = new ArrayList<>();
        for (Movies.View m : page.items()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.id());
            row.put("title", m.title());
            row.put("group", switch (m.status()) {
                case "now" -> "Đang chiếu";
                case "soon" -> "Sắp chiếu";
                default -> "Đang mở thông tin";
            });
            row.put("releaseDate", m.releaseDate() == null ? null : m.releaseDate().format(DATE_VN));
            row.put("durationMinutes", m.durationMinutes());
            row.put("ageRating", m.ageRating());
            row.put("director", m.director());
            row.put("country", m.country());
            row.put("language", m.language());
            row.put("genres", m.genres().stream().map(Movies.GenreView::name).toList());
            row.put("path", "/movies/" + m.id());
            items.add(row);
            if (items.size() <= 3) {
                links.add("Xem phim: " + truncate(m.title(), 36), "/movies/" + m.id());
            }
        }
        links.add("Danh sách phim", "/#films");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("todayVietnam", todayVn().toString());
        out.put("totalFound", page.total());
        out.put("returnedCount", items.size());
        out.put("availableGenres", publicGenres.stream().map(Movies.GenreView::name).toList());
        out.put("movies", items);
        return out;
    }

    private Map<String, Object> getMovieDetail(Map<String, Object> args, LinkCollector links) {
        Long movieId = positiveLong(args.get("movieId"));
        if (movieId == null) {
            return Map.of("found", false, "message", "Mã phim không hợp lệ.");
        }
        try {
            Movies.View detail = movies.detail(null, movieId, true);
            Reviews.Summary rating = reviews.list(movieId, 0, 1).summary();
            links.add("Xem phim: " + truncate(detail.title(), 36), "/movies/" + detail.id());
            links.add("Xem lịch chiếu", "/showtimes");

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("found", true);
            out.put("id", detail.id());
            out.put("title", detail.title());
            out.put("group", switch (detail.status()) {
                case "now" -> "Đang chiếu";
                case "soon" -> "Sắp chiếu";
                default -> "Đang mở thông tin";
            });
            out.put("description", truncate(detail.description(), 1000));
            out.put("director", detail.director());
            out.put("durationMinutes", detail.durationMinutes());
            out.put("releaseDate", detail.releaseDate() == null ? null : detail.releaseDate().format(DATE_VN));
            out.put("ageRating", detail.ageRating());
            out.put("country", detail.country());
            out.put("language", detail.language());
            out.put("genres", detail.genres().stream().map(Movies.GenreView::name).toList());
            out.put("ratingAverage", rating.average());
            out.put("ratingCount", rating.total());
            out.put("path", "/movies/" + detail.id());
            return out;
        } catch (Movies.Failure e) {
            return Map.of("found", false, "message", "Không tìm thấy phim đang công bố.");
        }
    }

    private Map<String, Object> getShowtimesAndPrices(Map<String, Object> args, LinkCollector links) {
        LocalDate today = todayVn();
        LocalDate date = today;
        String rawDate = str(args.get("date"), 16);
        if (!rawDate.isEmpty()) {
            try {
                LocalDate parsed = LocalDate.parse(rawDate);
                if (parsed.isBefore(today) || parsed.isAfter(today.plusDays(14))) {
                    return Map.of(
                            "dateVietnam", rawDate,
                            "todayVietnam", today.toString(),
                            "showtimes", List.of(),
                            "note", "Chỉ hỗ trợ tra cứu lịch chiếu từ hôm nay đến 14 ngày tới.");
                }
                date = parsed;
            } catch (DateTimeParseException e) {
                return Map.of("error", "Ngày chiếu phải có định dạng YYYY-MM-DD.");
            }
        }
        Long movieId = positiveLong(args.get("movieId"));
        List<Showtimes.View> found = showtimes.list(date, movieId, null, null, true);
        List<Showtimes.View> capped = found.size() > MAX_SHOWTIMES ? found.subList(0, MAX_SHOWTIMES) : found;

        List<Long> showIds = capped.stream().map(v -> Long.valueOf(v.id())).toList();
        Map<Long, List<AssistantDataStore.SeatPrice>> pricesByShow = dataStore.publicShowtimePrices(showIds);
        Instant salesCutoff = clock.instant().plus(Duration.ofMinutes(15));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Showtimes.View s : capped) {
            long sid = Long.parseLong(s.id());
            ZonedDateTime startVn = s.startAt().atZone(VIETNAM);
            ZonedDateTime endVn = s.endAt().atZone(VIETNAM);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("showtimeId", s.id());
            row.put("movieId", s.movieId());
            row.put("movieTitle", s.title());
            row.put("room", s.roomName());
            row.put("dateVietnam", startVn.format(DATE_VN));
            row.put("startTimeVietnam", startVn.format(TIME_VN));
            row.put("endTimeVietnam", endVn.format(TIME_VN));
            row.put("onlineSalesOpen", s.startAt().isAfter(salesCutoff));
            List<Map<String, Object>> priceList = pricesByShow.getOrDefault(sid, List.of()).stream()
                    .map(p -> Map.<String, Object>of(
                            "seatType", p.seatType(),
                            "priceVnd", p.unitPrice().stripTrailingZeros().toPlainString()))
                    .toList();
            row.put("prices", priceList);
            rows.add(row);
            if (rows.size() <= 2) {
                links.add("Xem phim: " + truncate(s.title(), 36), "/movies/" + s.movieId());
            }
        }
        links.add("Lịch chiếu ngày " + date.format(DATE_VN), "/showtimes?date=" + date);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dateVietnam", date.format(DATE_VN));
        out.put("isoDate", date.toString());
        out.put("totalShowtimes", found.size());
        out.put("returnedCount", rows.size());
        out.put("defaultReferencePricesVnd", Map.of(
                "Thường (1 chỗ)", "80000",
                "VIP (1 chỗ)", "100000",
                "Đôi / Couple (2 chỗ)", "180000"));
        out.put("showtimes", rows);
        return out;
    }

    private Map<String, Object> getFoodMenu(LinkCollector links) {
        var menu = foods.menu(true);
        var capped = menu.size() > MAX_FOODS ? menu.subList(0, MAX_FOODS) : menu;
        List<Map<String, Object>> items = capped.stream().map(item -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", item.name());
            row.put("category", switch (item.category()) {
                case "POPCORN" -> "Bắp";
                case "DRINK" -> "Nước";
                case "COMBO" -> "Combo";
                default -> item.category();
            });
            row.put("description", truncate(item.description(), 250));
            row.put("priceVnd", item.price().stripTrailingZeros().toPlainString());
            return row;
        }).toList();
        links.add("Xem lịch chiếu & đặt vé", "/showtimes");
        return Map.of(
                "totalAvailable", menu.size(),
                "maxItemsPerBooking", 10,
                "items", items);
    }

    private Map<String, Object> getCinemaInfoAndPolicies(Map<String, Object> args, LinkCollector links) {
        String topic = str(args.get("topic"), 24).toLowerCase(Locale.ROOT);
        Map<String, Object> out = new LinkedHashMap<>();
        if (topic.isEmpty() || topic.equals("all") || topic.equals("general")) {
            out.put("cinemaName", "Cinema");
            out.put("scope", "Một rạp chiếu phim gồm 7 phòng chiếu với 1.000 chỗ ngồi (Thường, VIP, Đôi/Couple).");
            out.put("address", "450-451 Đ. Lê Văn Việt, Tăng Nhơn Phú, Hồ Chí Minh, Việt Nam");
            out.put("openingHours", "09:00–01:00 hôm sau, hằng ngày");
            out.put("hotline", "0586 717 119");
            out.put("email", "ngtoan8906@gmail.com");
            links.add("Về rạp Cinema", "/info/about");
            links.add("Liên hệ", "/info/contact");
        }
        if (topic.isEmpty() || topic.equals("all") || topic.equals("pricing")) {
            out.put("defaultTicketPrices", Map.of(
                    "Ghế Thường", "80.000 VND / chỗ",
                    "Ghế VIP", "100.000 VND / chỗ",
                    "Ghế Đôi (Couple)", "180.000 VND / đôi (2 chỗ)",
                    "note", "Giá mặc định tham khảo; giá thực tế hiển thị theo từng suất chiếu cụ thể khi chọn ghế."));
            links.add("Xem lịch chiếu", "/showtimes");
        }
        if (topic.isEmpty() || topic.equals("all") || topic.equals("booking")) {
            out.put("bookingRules", List.of(
                    "Mỗi đơn giữ từ 1 đến 8 chỗ ngồi (giữ toàn bộ hoặc không giữ ghế nào).",
                    "Thời hạn giữ ghế bằng thời điểm sớm hơn giữa lúc giữ + 5 phút và 15 phút trước giờ chiếu; tải lại trang hoặc đổi ghế không gia hạn.",
                    "Đóng bán vé trực tuyến 15 phút trước giờ bắt đầu suất chiếu.",
                    "Có thể chọn thêm tối đa 10 món bắp/nước/combo cùng đơn.",
                    "Thanh toán trực tuyến qua VNPay Sandbox; vé QR xuất trình hiển thị trong mục Đơn của tôi cho đến khi suất chiếu kết thúc.",
                    "Đánh giá phim áp dụng cho khách đã có vé hợp lệ của đơn xác nhận (không hủy) và suất chiếu đã kết thúc (1 đánh giá / 1 phim)."));
            links.add("Hướng dẫn đặt vé", "/info/guide");
        }
        if (topic.isEmpty() || topic.equals("all") || topic.equals("cancel")) {
            out.put("cancellationPolicy", List.of(
                    "Khách chỉ có thể hủy toàn bộ đơn ở trạng thái đã xác nhận (CONFIRMED) khi còn ít nhất 60 phút trước giờ chiếu.",
                    "Không hỗ trợ hủy từng ghế, đổi vé hoặc hoàn tiền từng phần.",
                    "Khi hủy đủ điều kiện, toàn bộ tiền vé và bắp/nước thuộc đơn được đưa vào quy trình hoàn tiền."));
            links.add("Chính sách rạp", "/info/policies");
        }
        return out;
    }

    private LocalDate todayVn() {
        return LocalDate.now(clock.withZone(VIETNAM));
    }

    private static String str(Object value, int maxLen) {
        if (value == null) return "";
        String cleaned = value.toString().replaceAll("[\\p{Cntrl}&&[^\n\t]]", "").strip();
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen) + "…";
    }

    private static Long positiveLong(Object value) {
        if (value == null) return null;
        try {
            if (value instanceof Number n) {
                BigDecimal bd = new BigDecimal(n.toString());
                if (bd.stripTrailingZeros().scale() > 0) return null;
                long parsed = bd.longValueExact();
                return parsed > 0 ? parsed : null;
            }
            long parsed = Long.parseLong(value.toString().strip());
            return parsed > 0 ? parsed : null;
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private static List<AssistantModel.ToolDeclaration> buildDeclarations() {
        return List.of(
                new AssistantModel.ToolDeclaration(
                        "search_movies",
                        "Tra cứu danh sách phim đang công bố tại rạp Cinema (lọc theo đang chiếu, sắp chiếu, thể loại hoặc từ khóa).",
                        Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "group", Map.of(
                                                "type", "STRING",
                                                "description", "Nhóm phim: 'now' (đang chiếu), 'soon' (sắp chiếu), hoặc 'all' (tất cả phim công bố)."),
                                        "genre", Map.of(
                                                "type", "STRING",
                                                "description", "Tên thể loại phim tiếng Việt nếu khách hỏi theo thể loại (ví dụ: Hành động, Kinh dị, Hoạt hình)."),
                                        "keyword", Map.of(
                                                "type", "STRING",
                                                "description", "Từ khóa tên phim hoặc đạo diễn cần tìm.")))),
                new AssistantModel.ToolDeclaration(
                        "get_movie_detail",
                        "Xem chi tiết một phim đang công bố (mô tả, đạo diễn, thời lượng, nhãn tuổi, thể loại, ngày khởi chiếu, điểm đánh giá trung bình).",
                        Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "movieId", Map.of(
                                                "type", "STRING",
                                                "description", "Mã ID của phim lấy từ search_movies hoặc get_showtimes_and_prices.")),
                                "required", List.of("movieId"))),
                new AssistantModel.ToolDeclaration(
                        "get_showtimes_and_prices",
                        "Tra cứu lịch chiếu công khai còn mở bán theo ngày Việt Nam (từ hôm nay đến 14 ngày tới) kèm giá vé từng loại ghế (Thường, VIP, Đôi).",
                        Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "date", Map.of(
                                                "type", "STRING",
                                                "description", "Ngày chiếu theo định dạng YYYY-MM-DD (giờ Việt Nam). Bỏ trống sẽ lấy hôm nay."),
                                        "movieId", Map.of(
                                                "type", "STRING",
                                                "description", "Mã phim (tùy chọn) để lọc lịch chiếu của riêng một phim.")))),
                new AssistantModel.ToolDeclaration(
                        "get_food_menu",
                        "Tra cứu thực đơn bắp, nước và combo hiện đang bán tại rạp Cinema kèm giá VND.",
                        Map.of()),
                new AssistantModel.ToolDeclaration(
                        "get_cinema_info_and_policies",
                        "Tra cứu thông tin rạp Cinema (địa chỉ, giờ mở cửa, hotline, email), bảng giá vé mặc định, quy định đặt/giữ ghế và chính sách hủy vé/hoàn tiền.",
                        Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "topic", Map.of(
                                                "type", "STRING",
                                                "description", "Chủ đề: 'general', 'pricing', 'booking', 'cancel', hoặc 'all'.")))));
    }
}
