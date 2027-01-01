package com.qingyun.intelligentqa.repository;

import com.qingyun.intelligentqa.domain.AssistantMessage;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

@Repository
public class MessageRepository {

    private final JdbcTemplate jdbcTemplate;
    private final RowMapper<AssistantMessage> rowMapper;

    public MessageRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.rowMapper = (resultSet, rowNum) -> new AssistantMessage(
                resultSet.getString("message_id"),
                resultSet.getString("conversation_id"),
                resultSet.getString("role"),
                resultSet.getString("content"),
                resultSet.getString("status"),
                resultSet.getString("answer_mode"),
                gateScore(resultSet),
                resultSet.getString("gate_reason"),
                resultSet.getString("decided_by"),
                resultSet.getObject("input_tokens", Integer.class),
                resultSet.getObject("output_tokens", Integer.class),
                resultSet.getString("model_id"),
                resultSet.getObject("latency_ms", Integer.class),
                readSuggestions(resultSet.getString("follow_up_suggestions")),
                List.of(),
                resultSet.getObject("created_at", LocalDateTime.class));
    }

    public void insert(AssistantMessage message) {
        String sql = """
                insert into qa_message(message_id, conversation_id, role, content, status,
                                       answer_mode, gate_score, gate_reason, decided_by,
                                       input_tokens, output_tokens, model_id, latency_ms,
                                       follow_up_suggestions, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        jdbcTemplate.update(sql,
                message.messageId(),
                message.conversationId(),
                message.role(),
                message.content(),
                message.status(),
                message.answerMode(),
                message.gateScore(),
                message.gateReason(),
                message.decidedBy(),
                message.inputTokens(),
                message.outputTokens(),
                message.modelId(),
                message.latencyMs(),
                writeSuggestions(message.followUpSuggestions()),
                message.createdAt());
    }

    public List<AssistantMessage> findByConversationId(String conversationId) {
        String sql = """
                select message_id, conversation_id, role, content, status, answer_mode, gate_score,
                       gate_reason, decided_by, input_tokens, output_tokens, model_id, latency_ms,
                       follow_up_suggestions, created_at
                from qa_message
                where conversation_id = ? and deleted_at is null
                order by created_at asc, id asc
                """;
        return jdbcTemplate.query(sql, rowMapper, conversationId);
    }

    public String findLastContent(String conversationId) {
        List<String> contents = jdbcTemplate.queryForList("""
                select content
                from qa_message
                where conversation_id = ? and deleted_at is null
                order by created_at desc, id desc
                limit 1
                """, String.class, conversationId);
        return contents.isEmpty() ? null : contents.get(0);
    }

    public int softDeleteByConversationId(String conversationId, LocalDateTime deletedAt) {
        String sql = """
                update qa_message
                set deleted_at = ?
                where conversation_id = ? and deleted_at is null
                """;
        return jdbcTemplate.update(sql, deletedAt, conversationId);
    }

    private String writeSuggestions(List<String> suggestions) {
        if (suggestions == null || suggestions.isEmpty()) {
            return "";
        }
        return suggestions.stream()
                .filter(StringUtils::hasText)
                .map(suggestion -> suggestion.replace('\n', ' ').replace('\r', ' '))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private List<String> readSuggestions(String value) {
        if (!StringUtils.hasText(value)) {
            return List.of();
        }
        return Arrays.stream(value.split("\n"))
                .filter(StringUtils::hasText)
                .toList();
    }

    private static Double gateScore(ResultSet resultSet) throws SQLException {
        BigDecimal value = resultSet.getBigDecimal("gate_score");
        return value == null ? null : value.doubleValue();
    }
}
