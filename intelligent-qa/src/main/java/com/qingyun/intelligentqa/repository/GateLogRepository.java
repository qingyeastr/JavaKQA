package com.qingyun.intelligentqa.repository;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 阈值门的判定日志，供后续阈值标定使用。
 */
@Repository
public class GateLogRepository {

    private final JdbcTemplate jdbcTemplate;

    public GateLogRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(
            String conversationId,
            String messageId,
            String questionHash,
            int recallCount,
            List<Double> topScores,
            Double gateScore,
            double highThreshold,
            double lowThreshold,
            String mode,
            String decidedBy) {
        String topScoresJson = topScores.stream()
                .map(score -> Double.toString(score))
                .collect(Collectors.joining(",", "[", "]"));
        jdbcTemplate.update("""
                insert into qa_gate_log(conversation_id, message_id, question_hash, recall_count,
                                        top_scores, gate_score, high_threshold, low_threshold, mode, decided_by)
                values (?, ?, ?, ?, cast(? as jsonb), ?, ?, ?, ?, ?)
                """,
                conversationId,
                messageId,
                questionHash,
                recallCount,
                topScoresJson,
                gateScore,
                highThreshold,
                lowThreshold,
                mode,
                decidedBy);
    }
}
