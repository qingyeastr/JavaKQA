package com.qingyun.intelligentqa.kb;

import java.time.LocalDateTime;

public record KbChunk(
        long id,
        long documentId,
        int chunkIndex,
        String sectionTitle,
        String content,
        Integer charCount,
        LocalDateTime createdAt) {
}
