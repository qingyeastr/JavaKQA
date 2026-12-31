package com.qingyun.intelligentqa.kb;

import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

@Repository
public class KbDocumentRepository {

    private static final String COLUMNS = """
            id, doc_key, title, tech_category, source_type, source_url, file_name, file_size,
            storage_path, content_hash, chunk_count, status, error_message, uploaded_by,
            parsed_at, created_at, updated_at
            """;

    private static final RowMapper<KbDocument> ROW_MAPPER = (resultSet, rowNum) -> new KbDocument(
            resultSet.getLong("id"),
            resultSet.getString("doc_key"),
            resultSet.getString("title"),
            resultSet.getString("tech_category"),
            resultSet.getString("source_type"),
            resultSet.getString("source_url"),
            resultSet.getString("file_name"),
            resultSet.getObject("file_size", Long.class),
            resultSet.getString("storage_path"),
            resultSet.getString("content_hash"),
            resultSet.getInt("chunk_count"),
            resultSet.getString("status"),
            resultSet.getString("error_message"),
            resultSet.getString("uploaded_by"),
            resultSet.getObject("parsed_at", LocalDateTime.class),
            resultSet.getObject("created_at", LocalDateTime.class),
            resultSet.getObject("updated_at", LocalDateTime.class));

    private final JdbcTemplate jdbcTemplate;

    public KbDocumentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long insert(KbDocument document) {
        String sql = """
                insert into kb_document(doc_key, title, tech_category, source_type, source_url,
                                        file_name, file_size, storage_path, content_hash, chunk_count,
                                        status, error_message, uploaded_by, parsed_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, new String[] {"id"});
            statement.setString(1, document.docKey());
            statement.setString(2, document.title());
            statement.setString(3, document.techCategory());
            statement.setString(4, document.sourceType());
            statement.setString(5, document.sourceUrl());
            statement.setString(6, document.fileName());
            if (document.fileSize() == null) {
                statement.setNull(7, java.sql.Types.BIGINT);
            } else {
                statement.setLong(7, document.fileSize());
            }
            statement.setString(8, document.storagePath());
            statement.setString(9, document.contentHash());
            statement.setInt(10, document.chunkCount());
            statement.setString(11, document.status());
            statement.setString(12, document.errorMessage());
            statement.setString(13, document.uploadedBy());
            statement.setObject(14, document.parsedAt());
            statement.setObject(15, document.createdAt());
            statement.setObject(16, document.updatedAt());
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("kb_document insert did not return an id");
        }
        return key.longValue();
    }

    public Optional<KbDocument> findActiveById(long id) {
        String sql = "select " + COLUMNS + " from kb_document where id = ? and deleted_at is null";
        return jdbcTemplate.query(sql, ROW_MAPPER, id).stream().findFirst();
    }

    public Optional<KbDocument> findActiveByContentHash(String contentHash) {
        String sql = "select " + COLUMNS
                + " from kb_document where content_hash = ? and deleted_at is null limit 1";
        return jdbcTemplate.query(sql, ROW_MAPPER, contentHash).stream().findFirst();
    }

    public List<KbDocument> findPage(String status, String category, String query, int limit, int offset) {
        Filter filter = filter(status, category, query);
        String sql = "select " + COLUMNS + " from kb_document" + filter.where()
                + " order by created_at desc, id desc limit ? offset ?";
        Object[] args = append(filter.args(), limit, offset);
        return jdbcTemplate.query(sql, ROW_MAPPER, args);
    }

    public long count(String status, String category, String query) {
        Filter filter = filter(status, category, query);
        Long count = jdbcTemplate.queryForObject(
                "select count(1) from kb_document" + filter.where(), Long.class, filter.args().toArray());
        return count == null ? 0 : count;
    }

    public void markParsing(long id, LocalDateTime now) {
        jdbcTemplate.update("""
                update kb_document
                set status = 'PARSING', error_message = null, updated_at = ?
                where id = ? and deleted_at is null
                """, now, id);
    }

    public void markReady(long id, int chunkCount, LocalDateTime now) {
        jdbcTemplate.update("""
                update kb_document
                set status = 'READY', chunk_count = ?, error_message = null, parsed_at = ?, updated_at = ?
                where id = ? and deleted_at is null
                """, chunkCount, now, now, id);
    }

    public void markFailed(long id, String errorMessage, LocalDateTime now) {
        jdbcTemplate.update("""
                update kb_document
                set status = 'FAILED', error_message = ?, updated_at = ?
                where id = ? and deleted_at is null
                """, truncate(errorMessage, 500), now, id);
    }

    public void markDeleted(long id, LocalDateTime now) {
        jdbcTemplate.update("""
                update kb_document set deleted_at = ?, updated_at = ?
                where id = ? and deleted_at is null
                """, now, now, id);
    }

    private Filter filter(String status, String category, String query) {
        StringBuilder where = new StringBuilder(" where deleted_at is null");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(status)) {
            where.append(" and status = ?");
            args.add(status.trim());
        }
        if (StringUtils.hasText(category)) {
            where.append(" and tech_category = ?");
            args.add(category.trim());
        }
        if (StringUtils.hasText(query)) {
            String pattern = "%" + query.trim() + "%";
            where.append(" and (title ilike ? or coalesce(source_url, '') ilike ? or coalesce(file_name, '') ilike ?)");
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        return new Filter(where.toString(), args);
    }

    private static Object[] append(List<Object> args, Object... extra) {
        List<Object> all = new ArrayList<>(args);
        all.addAll(List.of(extra));
        return all.toArray();
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record Filter(String where, List<Object> args) {
    }
}
