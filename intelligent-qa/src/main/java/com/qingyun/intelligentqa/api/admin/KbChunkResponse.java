package com.qingyun.intelligentqa.api.admin;

import com.qingyun.intelligentqa.kb.KbChunk;
import java.time.LocalDateTime;

public record KbChunkResponse(
        long id,
        long documentId,
        int chunkIndex,
        String sectionTitle,
        String content,
        Integer charCount,
        LocalDateTime createdAt) {

    public static KbChunkResponse from(KbChunk chunk) {
        return new KbChunkResponse(
                chunk.id(),
                chunk.documentId(),
                chunk.chunkIndex(),
                chunk.sectionTitle(),
                chunk.content(),
                chunk.charCount(),
                chunk.createdAt());
    }
}
