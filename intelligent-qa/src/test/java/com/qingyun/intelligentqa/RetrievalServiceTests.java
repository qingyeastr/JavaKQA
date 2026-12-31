package com.qingyun.intelligentqa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.qingyun.intelligentqa.remote.RuntimeConfigClient;
import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import com.qingyun.intelligentqa.retrieval.RetrievalCandidate;
import com.qingyun.intelligentqa.retrieval.RetrievalService;
import com.qingyun.intelligentqa.service.AssistantRuntimeConfigService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 关键词召回的集成测试：使用真实 PostgreSQL 与 pg_trgm。
 */
@SpringBootTest(properties = {
        "app.internal.token=test-internal-token",
        "app.kb.upload-dir=target/test-kb-retrieval",
        "app.runtime-config.refresh-interval-ms=3600000",
        "app.runtime-config.base-url=http://127.0.0.1:1"
})
class RetrievalServiceTests {

    private static final int DEFAULT_KEYWORD_TOP_K = 10;

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private AssistantRuntimeConfigService runtimeConfigService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private RuntimeConfigClient runtimeConfigClient;

    private final List<Long> createdDocumentIds = new ArrayList<>();

    @BeforeEach
    void resetKeywordTopK() {
        setKeywordTopK(DEFAULT_KEYWORD_TOP_K);
    }

    @AfterEach
    void cleanUp() {
        for (Long documentId : createdDocumentIds) {
            jdbcTemplate.update("delete from kb_chunk where document_id = ?", documentId);
            jdbcTemplate.update("delete from kb_document where id = ?", documentId);
        }
        createdDocumentIds.clear();
        setKeywordTopK(DEFAULT_KEYWORD_TOP_K);
    }

    @Test
    void shouldRecallChineseSubstringWithDocumentMetadata() {
        String suffix = uniqueSuffix();
        String sourceUrl = "https://docs.spring.io/spring-boot/reference/using/auto-configuration.html";
        long documentId = insertDocument("Spring Boot 自动配置 " + suffix, sourceUrl, "READY", null);
        String content = "Spring Boot 的自动配置会根据 classpath 和条件注解决定是否注册 Bean。"
                + suffix;
        long chunkId = insertChunk(documentId, 0, "自动配置 " + suffix, content, null);

        List<RetrievalCandidate> candidates = retrievalService.searchByKeyword("自动配置");

        RetrievalCandidate hit = findChunk(candidates, chunkId);
        assertEquals(documentId, hit.documentId());
        assertEquals("Spring Boot 自动配置 " + suffix, hit.documentTitle());
        assertEquals("自动配置 " + suffix, hit.sectionTitle());
        assertEquals(content, hit.content());
        assertEquals(sourceUrl, hit.sourceUrl());
        assertTrue(hit.score() > 0 && hit.score() <= 1);
    }

    @Test
    void shouldRecallChineseQuestionInsteadOfOnlyWholePhraseMatch() {
        long documentId = insertDocument("Spring Boot 自动配置原理", "https://example.test/auto-config", "READY",
                null);
        long chunkId = insertChunk(documentId, 0, "自动配置",
                "Spring Boot 的自动配置通过条件注解实现，能按需生效。", null);

        List<RetrievalCandidate> candidates = retrievalService
                .searchByKeyword("Spring Boot 的自动配置为什么能按需生效？");

        RetrievalCandidate hit = findChunk(candidates, chunkId);
        assertTrue(hit.score() > 0 && hit.score() <= 1);
    }

    @Test
    void shouldMatchEnglishWithoutCaseSensitivity() {
        long documentId = insertDocument("Spring Boot conditions", "https://example.test/conditions", "READY", null);
        long chunkId = insertChunk(documentId, 0, "Conditions",
                "Spring Boot uses @Conditional annotations to decide whether a bean is registered.", null);

        List<RetrievalCandidate> candidates = retrievalService.searchByKeyword("spring boot");

        assertTrue(candidates.stream().anyMatch(candidate -> candidate.chunkId() == chunkId));
    }

    @Test
    void shouldSortByScoreThenChunkIdAndRespectKeywordTopK() {
        String suffix = uniqueSuffix();
        long exactDocumentId = insertDocument("缓存穿透 " + suffix, "https://example.test/cache", "READY", null);
        long exactChunkId = insertChunk(exactDocumentId, 0, "缓存穿透",
                "缓存穿透是指查询一个一定不存在的数据。" + suffix, null);
        long partialDocumentId = insertDocument("缓存击穿 " + suffix, "https://example.test/cache", "READY", null);
        long partialFirstChunkId = insertChunk(partialDocumentId, 0, "缓存击穿",
                "缓存击穿是指热点 Key 失效的瞬间大量请求打到数据库。" + suffix, null);
        long partialSecondChunkId = insertChunk(partialDocumentId, 1, "缓存击穿",
                "缓存击穿是指热点 Key 失效的瞬间大量请求打到数据库。" + suffix, null);

        List<RetrievalCandidate> candidates = retrievalService.searchByKeyword("缓存穿透");
        assertEquals(exactChunkId, candidates.get(0).chunkId());
        for (int i = 1; i < candidates.size(); i++) {
            assertTrue(candidates.get(i - 1).score() >= candidates.get(i).score());
        }
        assertTrue(candidates.stream().allMatch(candidate -> candidate.score() >= 0 && candidate.score() <= 1));
        assertTrue(indexOfChunk(candidates, partialFirstChunkId) < indexOfChunk(candidates, partialSecondChunkId));
        assertEquals(chunkIds(candidates), chunkIds(retrievalService.searchByKeyword("缓存穿透")));

        setKeywordTopK(2);

        List<RetrievalCandidate> limited = retrievalService.searchByKeyword("缓存穿透");
        assertEquals(2, limited.size());
        assertEquals(chunkIds(candidates).subList(0, 2), chunkIds(limited));
    }

    @Test
    void shouldExcludeNonReadyOrSoftDeletedDocumentsAndChunks() {
        String token = uniqueToken();
        long readyDocumentId = insertDocument("过滤基线 " + token, "https://example.test/filter", "READY", null);
        long readyChunkId = insertChunk(readyDocumentId, 0, "过滤基线", "过滤测试 " + token, null);

        long parsingDocumentId = insertDocument("过滤 PARSING " + token, "https://example.test/filter", "PARSING",
                null);
        insertChunk(parsingDocumentId, 0, "过滤 PARSING", "过滤测试 " + token, null);
        long failedDocumentId = insertDocument("过滤 FAILED " + token, "https://example.test/filter", "FAILED", null);
        insertChunk(failedDocumentId, 0, "过滤 FAILED", "过滤测试 " + token, null);
        long pendingDocumentId = insertDocument("过滤 PENDING " + token, "https://example.test/filter", "PENDING",
                null);
        insertChunk(pendingDocumentId, 0, "过滤 PENDING", "过滤测试 " + token, null);
        long deletedDocumentId = insertDocument("过滤已删文档 " + token, "https://example.test/filter", "READY",
                LocalDateTime.now());
        insertChunk(deletedDocumentId, 0, "过滤已删文档", "过滤测试 " + token, null);
        long deletedChunkDocumentId = insertDocument("过滤已删切片 " + token, "https://example.test/filter",
                "READY", null);
        insertChunk(deletedChunkDocumentId, 0, "过滤已删切片", "过滤测试 " + token, LocalDateTime.now());

        List<RetrievalCandidate> candidates = retrievalService.searchByKeyword(token);

        assertEquals(List.of(readyChunkId), chunkIds(candidates));
    }

    @Test
    void shouldReturnEmptyListWhenNothingMatches() {
        long documentId = insertDocument("无命中基线", "https://example.test/none", "READY", null);
        insertChunk(documentId, 0, "无命中基线", "Spring Boot 使用条件注解决定是否注册 Bean。", null);

        assertTrue(retrievalService.searchByKeyword(uniqueToken()).isEmpty());
    }

    @Test
    void shouldReturnEmptyListForBlankQuestion() {
        assertTrue(retrievalService.searchByKeyword("").isEmpty());
        assertTrue(retrievalService.searchByKeyword("   \t\n").isEmpty());
        assertTrue(retrievalService.searchByKeyword(null).isEmpty());
    }

    @Test
    void shouldNotModifyKnowledgeBaseDuringRetrieval() {
        long documentId = insertDocument("只读测试", "https://example.test/readonly", "READY", null);
        insertChunk(documentId, 0, "只读测试", "Spring Boot 的自动配置通过条件注解实现。", null);
        String before = knowledgeBaseSnapshot();

        assertFalse(retrievalService.searchByKeyword("自动配置").isEmpty());

        assertEquals(before, knowledgeBaseSnapshot());
    }

    @Test
    void shouldUseUpdatedKeywordTopKOnNextCall() {
        String token = uniqueToken();
        long firstDocumentId = insertDocument("TopK 一 " + token, "https://example.test/topk", "READY", null);
        insertChunk(firstDocumentId, 0, "TopK 一", "TopK 配置测试 " + token, null);
        long secondDocumentId = insertDocument("TopK 二 " + token, "https://example.test/topk", "READY", null);
        insertChunk(secondDocumentId, 0, "TopK 二", "TopK 配置测试 " + token, null);
        assertEquals(2, retrievalService.searchByKeyword(token).size());

        setKeywordTopK(1);

        assertEquals(1, retrievalService.searchByKeyword(token).size());
        setKeywordTopK(2);
        assertEquals(2, retrievalService.searchByKeyword(token).size());
    }

    private void setKeywordTopK(int topK) {
        RuntimeConfigSnapshot current = runtimeConfigService.getSnapshot();
        RuntimeConfigSnapshot.RetrievalConfig retrieval = current.retrieval();
        RuntimeConfigSnapshot updated = new RuntimeConfigSnapshot(
                current.model(),
                new RuntimeConfigSnapshot.RetrievalConfig(
                        topK,
                        retrieval.semanticTopK(),
                        retrieval.hybridWeight(),
                        retrieval.similarityThreshold(),
                        retrieval.minRecallCount(),
                        retrieval.gateHighThreshold(),
                        retrieval.gateLowThreshold()),
                current.prompt(),
                current.system());
        when(runtimeConfigClient.fetch()).thenReturn(Optional.of(updated));
        runtimeConfigService.refresh();
    }

    private long insertDocument(String title, String sourceUrl, String status, LocalDateTime deletedAt) {
        String docKey = "retrieval-test-" + uniqueToken();
        Long id = jdbcTemplate.queryForObject("""
                insert into kb_document(doc_key, title, tech_category, source_type, source_url, status, deleted_at)
                values (?, ?, 'test', 'manual', ?, ?, ?)
                returning id
                """, Long.class, docKey, title, sourceUrl, status, deletedAt);
        createdDocumentIds.add(id);
        return id;
    }

    private long insertChunk(
            long documentId, int chunkIndex, String sectionTitle, String content, LocalDateTime deletedAt) {
        Long id = jdbcTemplate.queryForObject("""
                insert into kb_chunk(document_id, chunk_index, section_title, content, char_count, content_tsv,
                                     deleted_at)
                values (?, ?, ?, ?, ?, to_tsvector('simple', ?), ?)
                returning id
                """, Long.class, documentId, chunkIndex, sectionTitle, content, content.length(), content, deletedAt);
        return id;
    }

    private String knowledgeBaseSnapshot() {
        String documents = jdbcTemplate.queryForObject("""
                select count(*) || ':' || coalesce(md5(string_agg(d::text, '|' order by d.id)), '')
                from kb_document d
                """, String.class);
        String chunks = jdbcTemplate.queryForObject("""
                select count(*) || ':' || coalesce(md5(string_agg(c::text, '|' order by c.id)), '')
                from kb_chunk c
                """, String.class);
        return documents + "||" + chunks;
    }

    private static RetrievalCandidate findChunk(List<RetrievalCandidate> candidates, long chunkId) {
        return candidates.stream()
                .filter(candidate -> candidate.chunkId() == chunkId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("未召回期望的切片 " + chunkId));
    }

    private static int indexOfChunk(List<RetrievalCandidate> candidates, long chunkId) {
        for (int i = 0; i < candidates.size(); i++) {
            if (candidates.get(i).chunkId() == chunkId) {
                return i;
            }
        }
        throw new AssertionError("未召回期望的切片 " + chunkId);
    }

    private static List<Long> chunkIds(List<RetrievalCandidate> candidates) {
        return candidates.stream().map(RetrievalCandidate::chunkId).toList();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String uniqueToken() {
        return "retrieval" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }
}
