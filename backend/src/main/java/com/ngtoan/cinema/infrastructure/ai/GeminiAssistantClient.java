package com.ngtoan.cinema.infrastructure.ai;

import com.ngtoan.cinema.application.chat.AssistantModel;
import com.ngtoan.cinema.application.chat.ChatFailure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;

/**
 * Gemini REST API adapter using Spring RestClient + x-goog-api-key header.
 * Never logs or exposes API keys or raw provider error payloads.
 */
@Component
public class GeminiAssistantClient implements AssistantModel {
    private static final Logger LOG = LoggerFactory.getLogger(GeminiAssistantClient.class);
    private static final String SAFE_MODEL = "[A-Za-z0-9._-]{1,64}";
    private static final Set<String> SAFE_RPC_STATUSES = Set.of(
            "INVALID_ARGUMENT", "UNAUTHENTICATED", "PERMISSION_DENIED",
            "NOT_FOUND", "RESOURCE_EXHAUSTED", "FAILED_PRECONDITION",
            "INTERNAL", "UNAVAILABLE", "DEADLINE_EXCEEDED");
    private static final Set<String> SAFE_REASONS = Set.of(
            "API_KEY_INVALID", "API_KEY_SERVICE_BLOCKED", "API_KEY_HTTP_REFERRER_BLOCKED",
            "API_KEY_IP_ADDRESS_BLOCKED", "RATE_LIMIT_EXCEEDED", "QUOTA_EXCEEDED",
            "SERVICE_DISABLED", "BILLING_DISABLED");

    private final RestClient client;
    private final ObjectMapper json;
    private final boolean enabledFlag;
    private final String apiKey;
    private final String model;

    public GeminiAssistantClient(
            ObjectMapper json,
            @Value("${cinema.gemini.enabled:false}") boolean enabledFlag,
            @Value("${cinema.gemini.api-key:}") String apiKey,
            @Value("${cinema.gemini.model:gemini-3.5-flash-lite}") String model,
            @Value("${cinema.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
            @Value("${cinema.gemini.timeout-seconds:15}") int timeoutSeconds) {
        this.json = json;
        this.enabledFlag = enabledFlag;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.model = model == null ? "" : model.strip();
        if (timeoutSeconds < 1 || timeoutSeconds > 60) {
            throw new IllegalArgumentException("Invalid Gemini timeout configuration");
        }
        if (enabledFlag && !this.model.matches(SAFE_MODEL)) {
            throw new IllegalArgumentException("Invalid Gemini model name");
        }
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeoutSeconds)).build());
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public boolean enabled() {
        return enabledFlag && !apiKey.isBlank() && model.matches(SAFE_MODEL);
    }

    @Override
    public ModelTurn generate(String systemInstruction, List<ConversationTurn> turns, List<ToolDeclaration> tools) {
        if (!enabled()) {
            throw new ChatFailure(503, "chat_disabled", "Trợ lý Cinema hiện chưa được cấu hình.");
        }
        Map<String, Object> payload = buildPayload(systemInstruction, turns, tools);
        String body;
        try {
            body = client.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", apiKey)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            logSafeHttpFailure(status, e.getResponseBodyAsString());
            if (status == 429) {
                throw new ChatFailure(503, "chat_provider_busy",
                        "Trợ lý AI đang tạm quá tải lượt hỏi. Bạn vui lòng đợi một lát rồi thử lại nhé.");
            }
            throw new ChatFailure(503, "chat_provider_unavailable",
                    "Trợ lý AI tạm thời không phản hồi. Bạn vui lòng thử lại sau hoặc xem trực tiếp mục Phim và Lịch chiếu.");
        } catch (RestClientException e) {
            LOG.warn("gemini_transport_error type={} model={}", e.getClass().getSimpleName(), model);
            throw new ChatFailure(503, "chat_provider_timeout",
                    "Kết nối tới trợ lý AI bị gián đoạn. Bạn vui lòng thử lại sau ít giây.");
        }
        return parseResponse(body);
    }

    private Map<String, Object> buildPayload(
            String systemInstruction,
            List<ConversationTurn> turns,
            List<ToolDeclaration> tools) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))));

        List<Map<String, Object>> contents = new ArrayList<>();
        for (ConversationTurn turn : turns) {
            if (turn.rawParts() != null && !turn.rawParts().isEmpty()) {
                contents.add(Map.of("role", turn.role(), "parts", turn.rawParts()));
            } else if (turn.toolResults() != null && !turn.toolResults().isEmpty()) {
                List<Map<String, Object>> responseParts = turn.toolResults().stream()
                        .map(tr -> Map.<String, Object>of("functionResponse", Map.of(
                                "name", tr.name(),
                                "response", tr.response())))
                        .toList();
                contents.add(Map.of("role", "user", "parts", responseParts));
            } else if (turn.text() != null) {
                contents.add(Map.of("role", turn.role(), "parts", List.of(Map.of("text", turn.text()))));
            }
        }
        payload.put("contents", contents);

        if (tools != null && !tools.isEmpty()) {
            List<Map<String, Object>> decls = tools.stream()
                    .map(t -> {
                        Map<String, Object> decl = new LinkedHashMap<>();
                        decl.put("name", t.name());
                        decl.put("description", t.description());
                        if (t.parameters() != null && !t.parameters().isEmpty()) {
                            decl.put("parameters", t.parameters());
                        }
                        return decl;
                    })
                    .toList();
            payload.put("tools", List.of(Map.of("functionDeclarations", decls)));
        }

        payload.put("generationConfig", Map.of(
                "temperature", 0.3,
                "maxOutputTokens", 2048));
        return payload;
    }

    private void logSafeHttpFailure(int httpStatus, String rawBody) {
        String safeRpc = "UNKNOWN";
        String safeReason = "NONE";
        if (rawBody != null && !rawBody.isBlank()) {
            try {
                JsonNode err = json.readTree(rawBody).path("error");
                String rpc = err.path("status").asString("");
                if (SAFE_RPC_STATUSES.contains(rpc)) {
                    safeRpc = rpc;
                }
                JsonNode details = err.path("details");
                if (details.isArray()) {
                    for (JsonNode detail : details) {
                        String reason = detail.path("reason").asString("");
                        if (SAFE_REASONS.contains(reason)) {
                            safeReason = reason;
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
                // Never log raw provider body or exception text.
            }
        }
        LOG.warn("gemini_http_error status={} rpcStatus={} reason={} model={}", httpStatus, safeRpc, safeReason, model);
    }

    @SuppressWarnings("unchecked")
    private ModelTurn parseResponse(String body) {
        if (body == null || body.isBlank()) {
            throw new ChatFailure(503, "chat_provider_invalid", "Trợ lý AI trả về phản hồi rỗng. Vui lòng thử lại.");
        }
        try {
            JsonNode root = json.readTree(body);
            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new ChatFailure(503, "chat_provider_blocked",
                        "Trợ lý chưa thể trả lời câu hỏi này. Bạn hãy hỏi về phim, lịch chiếu, giá vé hoặc bắp nước tại Cinema nhé.");
            }
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                return new ModelTurn("", List.of(), List.of());
            }

            StringBuilder text = new StringBuilder();
            List<ToolCall> calls = new ArrayList<>();
            List<Map<String, Object>> rawParts = new ArrayList<>();

            for (JsonNode part : parts) {
                rawParts.add(json.convertValue(part, Map.class));
                if (part.has("functionCall")) {
                    JsonNode fc = part.path("functionCall");
                    String name = fc.path("name").asString("");
                    Map<String, Object> args = fc.has("args") && fc.path("args").isObject()
                            ? json.convertValue(fc.path("args"), Map.class)
                            : Map.of();
                    if (!name.isBlank()) {
                        calls.add(new ToolCall(name, args));
                    }
                } else if (part.has("text") && !part.path("thought").asBoolean(false)) {
                    String chunk = part.path("text").asString("");
                    if (!chunk.isEmpty()) {
                        text.append(chunk);
                    }
                }
            }
            return new ModelTurn(text.toString().strip(), calls, rawParts);
        } catch (ChatFailure e) {
            throw e;
        } catch (Exception e) {
            throw new ChatFailure(503, "chat_provider_invalid",
                    "Không thể đọc phản hồi từ trợ lý AI. Vui lòng thử lại sau.");
        }
    }
}
