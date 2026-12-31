package com.qingyun.systemconfig.knowledge;

import java.time.LocalDateTime;

public record KbChunkView(
        long id,
        long documentId,
        int chunkIndex,
        String sectionTitle,
        String content,
        Integer charCount,
        LocalDateTime createdAt) {
}
