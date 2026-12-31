package com.qingyun.systemconfig.runtime;

/**
 * 供 intelligent-qa 拉取的运行时配置快照。
 *
 * <p>字段与 intelligent-qa 侧的配置快照同构；其中 apiKey 只通过带
 * X-Internal-Token 的机器接口返回，不进入登录后的运行时配置公开接口。</p>
 */
public record AssistantRuntimeConfigPayload(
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
