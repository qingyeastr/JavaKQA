package com.qingyun.intelligentqa.api.admin;

import com.qingyun.intelligentqa.kb.KbDocument;
import java.time.LocalDateTime;

public record KbDocumentResponse(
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

    public static KbDocumentResponse from(KbDocument document) {
        return new KbDocumentResponse(
                document.id(),
                document.docKey(),
                document.title(),
                document.techCategory(),
                document.sourceType(),
                document.sourceUrl(),
                document.fileName(),
                document.fileSize(),
                document.contentHash(),
                document.chunkCount(),
                document.status(),
                document.errorMessage(),
                document.uploadedBy(),
                document.parsedAt(),
                document.createdAt(),
                document.updatedAt());
    }
}
