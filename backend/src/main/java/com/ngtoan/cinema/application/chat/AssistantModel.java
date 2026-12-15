package com.ngtoan.cinema.application.chat;

import java.util.List;
import java.util.Map;

/** Port to the external LLM provider (implemented by GeminiAdapter; faked in CI tests). */
public interface AssistantModel {
    record ToolDeclaration(String name, String description, Map<String, Object> parameters) {}

    record ToolCall(String name, Map<String, Object> args) {}

    record ToolResult(String name, Map<String, Object> response) {}

    record ConversationTurn(
            String role,
            String text,
            List<Map<String, Object>> rawParts,
            List<ToolResult> toolResults) {
        public static ConversationTurn user(String text) {
            return new ConversationTurn("user", text, null, null);
        }

        public static ConversationTurn assistant(String text) {
            return new ConversationTurn("model", text, null, null);
        }

        public static ConversationTurn modelRaw(List<Map<String, Object>> parts) {
            return new ConversationTurn("model", null, parts, null);
        }

        public static ConversationTurn toolResponses(List<ToolResult> results) {
            return new ConversationTurn("user", null, null, results);
        }
    }

    record ModelTurn(String text, List<ToolCall> calls, List<Map<String, Object>> rawModelParts) {}

    boolean enabled();

    ModelTurn generate(String systemInstruction, List<ConversationTurn> turns, List<ToolDeclaration> tools);
}
