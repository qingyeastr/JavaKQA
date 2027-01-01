package com.qingyun.intelligentqa.api.assistant;

import java.time.LocalDateTime;
import java.util.List;

public record AssistantChatResponse(
        String conversationId,
        String userMessageId,
        String assistantMessageId,
        String answerMode,
        String status,
        String answer,
        List<AssistantCitationResponse> citations,
        List<String> followUpSuggestions,
        Gate gate,
        Usage usage,
        String modelId,
        Latency latency,
        LocalDateTime createdAt,
        ErrorDetail error) {

    public record Gate(Double score, double high, double low, String decidedBy, String reason) {
    }

    public record Usage(int inputTokens, int outputTokens) {
    }

    public record Latency(long retrievalMs, long gateMs, long generationMs, long totalMs) {
    }

    public record ErrorDetail(String code, String message) {
    }
}
