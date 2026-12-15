package com.ngtoan.cinema.api.chat;

import com.ngtoan.cinema.application.chat.ChatFailure;
import com.ngtoan.cinema.application.chat.CinemaAssistant;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    public record Request(String message, List<CinemaAssistant.HistoryItem> history) {}

    private final CinemaAssistant assistant;

    public ChatController(CinemaAssistant assistant) {
        this.assistant = assistant;
    }

    @GetMapping("/capability")
    public ResponseEntity<Map<String, Boolean>> capability() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("enabled", assistant.enabled()));
    }

    @PostMapping
    public ResponseEntity<CinemaAssistant.Reply> ask(@RequestBody Request request, HttpServletRequest http) {
        String message = request == null ? null : request.message();
        List<CinemaAssistant.HistoryItem> history = request == null ? null : request.history();
        CinemaAssistant.Reply reply = assistant.ask(message, history, http.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reply);
    }

    @ExceptionHandler(ChatFailure.class)
    public ResponseEntity<Map<String, String>> handleFailure(ChatFailure failure) {
        var builder = ResponseEntity.status(failure.status).cacheControl(CacheControl.noStore());
        if (failure.retryAfterSeconds > 0) {
            builder.header("Retry-After", Long.toString(failure.retryAfterSeconds));
        }
        return builder.body(Map.of("code", failure.code, "message", failure.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleBadJson() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("code", "invalid_chat_request", "message", "Dữ liệu gửi lên không hợp lệ."));
    }
}
