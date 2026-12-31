package com.qingyun.intelligentqa.kb;

import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class KbIngestTaskRepository {

    private static final RowMapper<KbIngestTask> ROW_MAPPER = (resultSet, rowNum) -> new KbIngestTask(
            resultSet.getLong("id"),
            resultSet.getLong("document_id"),
            resultSet.getString("task_type"),
            resultSet.getString("status"),
            resultSet.getObject("operator_id", Long.class),
            resultSet.getObject("started_at", LocalDateTime.class),
            resultSet.getObject("finished_at", LocalDateTime.class),
            resultSet.getString("error_message"));

    private final JdbcTemplate jdbcTemplate;

    public KbIngestTaskRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long start(long documentId, String taskType, Long operatorId, LocalDateTime now) {
        String sql = """
                insert into kb_ingest_task(document_id, task_type, status, operator_id, started_at)
                values (?, ?, 'RUNNING', ?, ?)
                """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, new String[] {"id"});
            statement.setLong(1, documentId);
            statement.setString(2, taskType);
            statement.setObject(3, operatorId);
            statement.setObject(4, now);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("kb_ingest_task insert did not return an id");
        }
        return key.longValue();
    }

    public void finish(long id, String status, String errorMessage, LocalDateTime now) {
        jdbcTemplate.update("""
                update kb_ingest_task
                set status = ?, error_message = ?, finished_at = ?
                where id = ?
                """, status, truncate(errorMessage, 500), now, id);
    }

    public Optional<KbIngestTask> findLatestByDocumentId(long documentId) {
        String sql = """
                select id, document_id, task_type, status, operator_id, started_at, finished_at, error_message
                from kb_ingest_task
                where document_id = ?
                order by started_at desc, id desc
                limit 1
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, documentId).stream().findFirst();
    }

    public List<KbIngestTask> findByDocumentId(long documentId) {
        String sql = """
                select id, document_id, task_type, status, operator_id, started_at, finished_at, error_message
                from kb_ingest_task
                where document_id = ?
                order by started_at desc, id desc
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, documentId);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
