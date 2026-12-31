package com.qingyun.intelligentqa.retrieval;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * 关键词召回的只读查询。
 */
@Repository
public class RetrievalRepository {

    private static final RowMapper<RetrievalCandidate> ROW_MAPPER = (resultSet, rowNum) -> new RetrievalCandidate(
            resultSet.getLong("chunk_id"),
            resultSet.getLong("document_id"),
            resultSet.getString("document_title"),
            resultSet.getString("section_title"),
            resultSet.getString("content"),
            resultSet.getString("source_url"),
            resultSet.getDouble("score"));

    private final JdbcTemplate jdbcTemplate;

    public RetrievalRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 取 READY 且未软删的切片，按关键词相关度降序返回，同分按 chunkId 升序。
     *
     * <p>pg_trgm 的 word_similarity 用来兜住中文子串 / 中文问句（默认的 simple 分词对中文
     * 整词匹配无效）；大小写不敏感的子串命中直接给 1；similarity 作为补充。
     * 分差只用于排序。</p>
     */
    public List<RetrievalCandidate> findKeywordCandidates(String question, int limit) {
        String sql = """
                select ranked.chunk_id,
                       ranked.document_id,
                       ranked.document_title,
                       ranked.section_title,
                       ranked.content,
                       ranked.source_url,
                       ranked.score
                from (
                    select c.id as chunk_id,
                           c.document_id,
                           d.title as document_title,
                           c.section_title,
                           c.content,
                           d.source_url,
                           least(1.0, greatest(
                               case when strpos(lower(c.content), lower(?)) > 0 then 1.0 else 0.0 end,
                               word_similarity(?, c.content),
                               similarity(?, c.content)
                           )) as score
                    from kb_chunk c
                    join kb_document d on d.id = c.document_id
                    where c.deleted_at is null
                      and d.deleted_at is null
                      and d.status = 'READY'
                ) ranked
                where ranked.score > 0
                order by ranked.score desc, ranked.chunk_id asc
                limit ?
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, question, question, question, limit);
    }
}
