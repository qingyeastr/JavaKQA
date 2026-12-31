package com.qingyun.intelligentqa.kb;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class KbChunkRepository {

    private static final RowMapper<KbChunk> ROW_MAPPER = (resultSet, rowNum) -> new KbChunk(
            resultSet.getLong("id"),
            resultSet.getLong("document_id"),
            resultSet.getInt("chunk_index"),
            resultSet.getString("section_title"),
            resultSet.getString("content"),
            resultSet.getObject("char_count", Integer.class),
            resultSet.getObject("created_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public KbChunkRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(long documentId, int chunkIndex, String sectionTitle, String content, LocalDateTime now) {
        jdbcTemplate.update("""
                        insert into kb_chunk(document_id, chunk_index, section_title, content,
                                             char_count, content_tsv, created_at)
                        values (?, ?, ?, ?, ?, to_tsvector('simple', ?), ?)
                        """,
                documentId,
                chunkIndex,
                sectionTitle,
                content,
                content.length(),
                content,
                now);
    }

    public List<KbChunk> findPage(long documentId, int limit, int offset) {
        String sql = """
                select id, document_id, chunk_index, section_title, content, char_count, created_at
                from kb_chunk
                where document_id = ? and deleted_at is null
                order by chunk_index asc, id asc
                limit ? offset ?
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, documentId, limit, offset);
    }

    public long count(long documentId) {
        Long count = jdbcTemplate.queryForObject("""
                select count(1) from kb_chunk where document_id = ? and deleted_at is null
                """, Long.class, documentId);
        return count == null ? 0 : count;
    }

    public void deleteByDocumentId(long documentId) {
        jdbcTemplate.update("delete from kb_chunk where document_id = ?", documentId);
    }

    public void softDeleteByDocumentId(long documentId, LocalDateTime now) {
        jdbcTemplate.update("""
                update kb_chunk set deleted_at = ?
                where document_id = ? and deleted_at is null
                """, now, documentId);
    }
}
