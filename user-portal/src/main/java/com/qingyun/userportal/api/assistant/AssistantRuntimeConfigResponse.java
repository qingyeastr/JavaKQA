package com.qingyun.userportal.api.assistant;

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
