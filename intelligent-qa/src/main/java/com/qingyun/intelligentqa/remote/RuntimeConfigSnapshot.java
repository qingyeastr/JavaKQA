package com.qingyun.intelligentqa.remote;

/**
 * intelligent-qa 内部使用的运行时配置快照，与 system-config 机器接口返回的
 * AssistantRuntimeConfigPayload 同构。包含 API Key，不能直接作为公开响应返回。
 */
public record RuntimeConfigSnapshot(
        ModelConfig model,
        RetrievalConfig retrieval,
        PromptConfig prompt,
        SystemSwitchConfig system) {

    public record ModelConfig(
            String modelId,
            String apiBaseUrl,
            String apiKey,
            boolean thinkingEnabled,
            int maxOutputTokens,
            double temperature,
            String embeddingModelName,
            int embeddingDimension,
            String embeddingApiUrl) {
    }

    public record RetrievalConfig(
            int keywordTopK,
            int semanticTopK,
            double hybridWeight,
            double similarityThreshold,
            int minRecallCount,
            double gateHighThreshold,
            double gateLowThreshold) {
    }

    public record PromptConfig(
            String systemTemplate,
            String groundedTemplate,
            String hybridTemplate,
            String generalTemplate,
            String refusedTemplate,
            int contextWindowSize,
            int answerMaxLength) {
    }

    public record SystemSwitchConfig(
            boolean knowledgeUploadEnabled,
            boolean feedbackEnabled,
            boolean analyticsEnabled) {
    }
}
