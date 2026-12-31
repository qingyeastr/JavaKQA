package com.qingyun.intelligentqa.kb;

import java.time.LocalDateTime;

public record KbDocument(
        long id,
        String docKey,
        String title,
        String techCategory,
        String sourceType,
        String sourceUrl,
        String fileName,
        Long fileSize,
        String storagePath,
        String contentHash,
        int chunkCount,
        String status,
        String errorMessage,
        String uploadedBy,
        LocalDateTime parsedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
