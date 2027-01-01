package com.qingyun.userportal.api.assistant;

public record AssistantCitationResponse(
        int index,
        Long documentId,
        Long chunkId,
        String documentTitle,
        String sectionTitle,
        String snippet,
        String sourceUrl,
        double score) {
}
