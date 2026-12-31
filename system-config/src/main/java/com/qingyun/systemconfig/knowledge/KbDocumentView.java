package com.qingyun.systemconfig.knowledge;

import java.time.LocalDateTime;

public record KbDocumentView(
        long id,
        String docKey,
        String title,
        String techCategory,
        String sourceType,
        String sourceUrl,
        String fileName,
        Long fileSize,
        String contentHash,
        int chunkCount,
        String status,
        String errorMessage,
        String uploadedBy,
        LocalDateTime parsedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
