package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.chat.AssistantDataStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Repository
public class JdbcAssistantDataStore implements AssistantDataStore {
    private static final List<SeatPrice> DEFAULT_PRICES = List.of(
            new SeatPrice("Thường", new BigDecimal("80000")),
            new SeatPrice("VIP", new BigDecimal("100000")),
            new SeatPrice("Đôi", new BigDecimal("180000")));

    private final JdbcTemplate jdbc;

    public JdbcAssistantDataStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<SeatPrice>> publicShowtimePrices(List<Long> showtimeIds) {
        if (showtimeIds == null || showtimeIds.isEmpty()) {
            return Map.of();
        }
        List<Long> uniqueIds = showtimeIds.stream().filter(Objects::nonNull).distinct().toList();
        if (uniqueIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(uniqueIds.size(), "?"));
        String sql = """
                SELECT s.ShowtimeID, st.Name, sp.UnitPrice
                FROM dbo.Showtime s
                JOIN dbo.Movie m ON m.MovieID = s.MovieID
                JOIN dbo.Room r ON r.RoomID = s.RoomID
                LEFT JOIN dbo.ShowtimePrice sp ON sp.ShowtimeID = s.ShowtimeID
                LEFT JOIN dbo.SeatType st ON st.SeatTypeID = sp.SeatTypeID
                WHERE s.ShowtimeID IN (%s)
                  AND s.Status = 'OPEN'
                  AND m.Status = 'PUBLISHED'
                  AND r.Status = 'ACTIVE'
                ORDER BY s.ShowtimeID, st.SeatTypeID
                """.formatted(placeholders);

        Set<Long> publicShowIds = new LinkedHashSet<>();
        Map<Long, LinkedHashMap<String, BigDecimal>> saved = new HashMap<>();
        jdbc.query(sql, rs -> {
            long showId = rs.getLong(1);
            publicShowIds.add(showId);
            String typeName = rs.getString(2);
            BigDecimal price = rs.getBigDecimal(3);
            if (typeName != null && price != null) {
                saved.computeIfAbsent(showId, k -> new LinkedHashMap<>()).put(typeName, price);
            }
        }, uniqueIds.toArray());

        Map<Long, List<SeatPrice>> result = new HashMap<>();
        for (Long showId : publicShowIds) {
            LinkedHashMap<String, BigDecimal> merged = new LinkedHashMap<>();
            for (SeatPrice def : DEFAULT_PRICES) {
                merged.put(def.seatType(), def.unitPrice());
            }
            Map<String, BigDecimal> custom = saved.get(showId);
            if (custom != null) {
                merged.putAll(custom);
            }
            List<SeatPrice> list = merged.entrySet().stream()
                    .map(e -> new SeatPrice(e.getKey(), e.getValue()))
                    .toList();
            result.put(showId, list);
        }
        return result;
    }
}
