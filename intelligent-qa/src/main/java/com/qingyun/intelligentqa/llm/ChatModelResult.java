package com.qingyun.intelligentqa.llm;

public record ChatModelResult(
        String content,
        int inputTokens,
        int outputTokens,
        String modelId) {
}
