package com.ngtoan.cinema.application.chat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/** Bounded process-local fixed-window rate limiter for public assistant requests. */
@Component
public class ChatLimiter {
    private record Window(long end, int attempts) {}

    private final Map<String, Window> windows = new HashMap<>();
    private final Clock clock;
    private final int ipLimit;
    private final int capacity;
    private final int seconds;

    public ChatLimiter(
            Clock clock,
            @Value("${cinema.gemini.ip-limit:20}") int ipLimit,
            @Value("${cinema.gemini.limiter-capacity:20000}") int capacity,
            @Value("${cinema.gemini.window-seconds:600}") int seconds) {
        this.clock = clock;
        this.ipLimit = ipLimit;
        this.capacity = capacity;
        this.seconds = seconds;
        if (ipLimit < 1 || capacity < 1 || seconds < 1) {
            throw new IllegalArgumentException("Invalid chat limiter configuration");
        }
    }

    public synchronized void check(String ip) {
        long now = clock.instant().getEpochSecond();
        windows.entrySet().removeIf(entry -> entry.getValue().end <= now);
        String key = "c:" + (ip == null || ip.isBlank() ? "unknown" : ip);
        Window current = windows.get(key);
        if (current != null && current.attempts >= ipLimit) {
            long retry = Math.max(1, current.end - now);
            throw new ChatFailure(429, "chat_rate_limited",
                    "Bạn gửi hơi nhiều câu hỏi liên tiếp. Vui lòng đợi một lát rồi thử lại.", retry);
        }
        if (current == null && windows.size() >= capacity) {
            throw new ChatFailure(429, "chat_rate_limited",
                    "Trợ lý đang có nhiều lượt hỏi cùng lúc. Vui lòng thử lại sau ít phút.", seconds);
        }
        windows.put(key, current == null ? new Window(now + seconds, 1) : new Window(current.end, current.attempts + 1));
    }

    public synchronized void reset() {
        windows.clear();
    }
}
