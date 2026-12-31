package com.qingyun.intelligentqa.api.assistant;

/**
 * 问答侧对外展示的运行时配置快照。
 *
 * <p>与内部快照相比，API Key 被替换为 apiKeyConfigured 布尔值，不对外回显密钥；
 * source 表示当前生效值的来源：remote（远端成功）、cached（上次成功快照）、local（本地配置）。</p>
 */
public record AssistantRuntimeConfigResponse(
        String source,
        ModelConfig model,
        RetrievalConfig retrieval,
        PromptConfig prompt,
        SystemSwitchConfig system) {

    public record ModelConfig(
            String modelId,
            String apiBaseUrl,
            boolean apiKeyConfigured,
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
