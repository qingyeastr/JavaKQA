package com.qingyun.intelligentqa.repository;

import com.qingyun.intelligentqa.domain.AssistantConversation;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ConversationRepository {

    private static final RowMapper<AssistantConversation> ROW_MAPPER = (resultSet, rowNum) -> new AssistantConversation(
            resultSet.getString("conversation_id"),
            resultSet.getString("user_id"),
            resultSet.getString("title"),
            resultSet.getString("status"),
            resultSet.getObject("last_message_at", LocalDateTime.class),
            resultSet.getObject("created_at", LocalDateTime.class),
            resultSet.getObject("updated_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public ConversationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(AssistantConversation conversation) {
        jdbcTemplate.update("""
                        insert into qa_conversation(conversation_id, user_id, title, status,
                                                    last_message_at, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?)
                        """,
                conversation.conversationId(),
                conversation.userId(),
                conversation.title(),
                conversation.status(),
                conversation.lastMessageAt(),
                conversation.createdAt(),
                conversation.updatedAt());
    }

    public Optional<AssistantConversation> findOwned(String conversationId, String userId) {
        String sql = """
                select conversation_id, user_id, title, status, last_message_at, created_at, updated_at
                from qa_conversation
                where conversation_id = ? and user_id = ? and deleted_at is null
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, conversationId, userId).stream().findFirst();
    }

    public List<AssistantConversation> findByUserId(String userId) {
        String sql = """
                select conversation_id, user_id, title, status, last_message_at, created_at, updated_at
                from qa_conversation
                where user_id = ? and deleted_at is null
                order by updated_at desc, id desc
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, userId);
    }

    public void update(AssistantConversation conversation) {
        String sql = """
                update qa_conversation
                set title = ?, status = ?, last_message_at = ?, updated_at = ?
                where conversation_id = ? and deleted_at is null
                """;
        jdbcTemplate.update(sql,
                conversation.title(),
                conversation.status(),
                conversation.lastMessageAt(),
                conversation.updatedAt(),
                conversation.conversationId());
    }

    public int softDelete(String conversationId, String userId, LocalDateTime deletedAt) {
        String sql = """
                update qa_conversation
                set deleted_at = ?, updated_at = ?
                where conversation_id = ? and user_id = ? and deleted_at is null
                """;
        return jdbcTemplate.update(sql, deletedAt, deletedAt, conversationId, userId);
    }

    public int countActive() {
        Integer count = jdbcTemplate.queryForObject(
                "select count(1) from qa_conversation where deleted_at is null", Integer.class);
        return count == null ? 0 : count;
    }
}
