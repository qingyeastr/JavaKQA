package com.qingyun.intelligentqa.kb;

import java.time.LocalDateTime;

public record KbIngestTask(
        long id,
        long documentId,
        String taskType,
        String status,
        Long operatorId,
        LocalDateTime startedAt,
        LocalDateTime finishedAt,
        String errorMessage) {
}
