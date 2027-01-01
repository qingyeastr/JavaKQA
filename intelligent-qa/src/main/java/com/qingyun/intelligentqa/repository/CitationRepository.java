package com.qingyun.intelligentqa.repository;

import com.qingyun.intelligentqa.domain.AssistantCitation;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class CitationRepository {

    private static final RowMapper<AssistantCitation> ROW_MAPPER = (resultSet, rowNum) -> new AssistantCitation(
            citationIndex(resultSet, rowNum),
            resultSet.getObject("document_id", Long.class),
            resultSet.getObject("chunk_id", Long.class),
            resultSet.getString("document_title"),
            resultSet.getString("section_title"),
            resultSet.getString("snippet"),
            resultSet.getString("source_url"),
            score(resultSet.getBigDecimal("score")));

    private final JdbcTemplate jdbcTemplate;

    public CitationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insertAll(String messageId, List<AssistantCitation> citations) {
        if (citations == null || citations.isEmpty()) {
            return;
        }
        String sql = """
                insert into qa_citation(message_id, document_id, chunk_id, document_title, section_title,
                                        snippet, source_url, score, citation_index)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        for (AssistantCitation citation : citations) {
            jdbcTemplate.update(sql,
                    messageId,
                    citation.documentId(),
                    citation.chunkId(),
                    citation.documentTitle(),
                    citation.sectionTitle(),
                    citation.snippet(),
                    citation.sourceUrl(),
                    citation.score(),
                    citation.index());
        }
    }

    public List<AssistantCitation> findByMessageId(String messageId) {
        String sql = """
                select citation_index, document_id, chunk_id, document_title, section_title,
                       snippet, source_url, score
                from qa_citation
                where message_id = ?
                order by citation_index asc nulls last, id asc
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, messageId);
    }

    private static double score(BigDecimal value) {
        return value == null ? 0.0 : value.doubleValue();
    }

    private static int citationIndex(java.sql.ResultSet resultSet, int rowNum) throws java.sql.SQLException {
        Integer value = resultSet.getObject("citation_index", Integer.class);
        return value == null ? rowNum + 1 : value;
    }
}
