package com.ngtoan.cinema;

import com.ngtoan.cinema.application.chat.AssistantModel;
import com.ngtoan.cinema.application.chat.ChatFailure;
import com.ngtoan.cinema.infrastructure.ai.GeminiAssistantClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

class GeminiAssistantClientTests {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void sendsKeyOnlyInHeaderParsesFunctionCallsAndSanitizesProviderErrors() throws Exception {
        AtomicInteger status = new AtomicInteger(200);
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> requestQuery = new AtomicReference<>();
        AtomicReference<String> keyHeader = new AtomicReference<>();
        AtomicReference<String> responseBody = new AtomicReference<>("""
                {
                  "candidates": [{
                    "content": {
                      "role": "model",
                      "parts": [
                        { "text": "internal reasoning", "thought": true },
                        { "functionCall": { "name": "search_movies", "args": { "group": "now" } }, "thoughtSignature": "sig-abc-123" }
                      ]
                    }
                  }]
                }
                """);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/gemini-3.5-flash-lite:generateContent", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            requestQuery.set(exchange.getRequestURI().getRawQuery());
            keyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            var client = new GeminiAssistantClient(json, true, "test-secret-gemini-key", "gemini-3.5-flash-lite", baseUrl, 3);
            assertThat(client.enabled()).isTrue();

            var turn = client.generate(
                    "System guardrails",
                    List.of(AssistantModel.ConversationTurn.user("Phim đang chiếu có gì?")),
                    List.of(
                            new AssistantModel.ToolDeclaration("search_movies", "Tìm phim", Map.of(
                                    "type", "OBJECT",
                                    "properties", Map.of("group", Map.of("type", "STRING")))),
                            new AssistantModel.ToolDeclaration("get_food_menu", "Xem thực đơn", Map.of())));

            assertThat(keyHeader.get()).isEqualTo("test-secret-gemini-key");
            assertThat(requestQuery.get()).isNull();
            assertThat(requestBody.get()).contains("systemInstruction", "System guardrails", "functionDeclarations", "search_movies", "get_food_menu");
            // Gemini v1beta rejects OBJECT parameters with empty properties; parameterless tools must omit parameters
            var declsNode = json.readTree(requestBody.get()).path("tools").get(0).path("functionDeclarations");
            assertThat(declsNode.get(0).has("parameters")).isTrue();
            assertThat(declsNode.get(1).has("parameters")).isFalse();
            assertThat(turn.text()).isEmpty();
            assertThat(turn.calls()).hasSize(1);
            assertThat(turn.calls().getFirst().name()).isEqualTo("search_movies");
            assertThat(turn.calls().getFirst().args()).containsEntry("group", "now");
            assertThat(turn.rawModelParts()).anySatisfy(part -> assertThat(part).containsEntry("thoughtSignature", "sig-abc-123"));

            // Final multi-part text reply must concatenate directly without inserting artificial newlines
            responseBody.set("""
                    {
                      "candidates": [{
                        "content": {
                          "role": "model",
                          "parts": [
                            { "text": "Không có" },
                            { "text": " gì ạ! Hiện có phim hành động đang chiếu." }
                          ]
                        }
                      }]
                    }
                    """);
            var finalTurn = client.generate("System guardrails", List.of(AssistantModel.ConversationTurn.user("Ok")), List.of());
            assertThat(finalTurn.calls()).isEmpty();
            assertThat(finalTurn.text()).isEqualTo("Không có gì ạ! Hiện có phim hành động đang chiếu.");

            // Provider HTTP errors never expose API key or raw body
            responseBody.set("{\"error\":{\"message\":\"secret-upstream-detail test-secret-gemini-key\"}}");
            for (int code : new int[]{400, 401, 403, 429, 500, 503}) {
                status.set(code);
                assertThatThrownBy(() -> client.generate("sys", List.of(AssistantModel.ConversationTurn.user("hi")), List.of()))
                        .isInstanceOfSatisfying(ChatFailure.class, failure -> {
                            assertThat(failure.status).isEqualTo(503);
                            assertThat(failure.getMessage()).doesNotContain("secret-upstream-detail", "test-secret-gemini-key");
                            assertThat(failure.getCause()).isNull();
                        });
            }

            // Invalid model name is rejected when enabled
            assertThatThrownBy(() -> new GeminiAssistantClient(json, true, "k", "../bad-model", baseUrl, 3))
                    .isInstanceOf(IllegalArgumentException.class);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void timeoutReturnsSanitizedUnavailableFailure() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/gemini-3.5-flash-lite:generateContent", exchange -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        try {
            var client = new GeminiAssistantClient(
                    json, true, "test-secret-key", "gemini-3.5-flash-lite",
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1);
            assertThatThrownBy(() -> client.generate("sys", List.of(AssistantModel.ConversationTurn.user("hi")), List.of()))
                    .isInstanceOfSatisfying(ChatFailure.class, failure -> {
                        assertThat(failure.status).isEqualTo(503);
                        assertThat(failure.code).isEqualTo("chat_provider_timeout");
                        assertThat(failure.getMessage()).doesNotContain("test-secret-key");
                    });
        } finally {
            release.countDown();
            server.stop(0);
        }
    }
}
