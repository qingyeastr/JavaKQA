package com.qingyun.intelligentqa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.qingyun.intelligentqa.llm.ChatModelClient;
import com.qingyun.intelligentqa.llm.ChatModelException;
import com.qingyun.intelligentqa.llm.ChatModelResult;
import com.qingyun.intelligentqa.remote.RuntimeConfigClient;
import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import com.qingyun.intelligentqa.retrieval.RetrievalService;
import com.qingyun.intelligentqa.service.AssistantRuntimeConfigService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * 0002 问答主链接口的验收场景：真实 PostgreSQL + 真实关键词召回，mock 模型调用。
 */
@SpringBootTest(properties = {
        "app.internal.token=test-internal-token",
        "app.kb.upload-dir=target/test-kb-chat",
        "app.runtime-config.refresh-interval-ms=3600000",
        "app.runtime-config.base-url=http://127.0.0.1:1"
})
class AssistantChatFlowTests {

    private static final String USER_HEADER = "X-Portal-User";
    private static final int DEFAULT_MIN_RECALL_COUNT = 3;
    private static final double DEFAULT_HIGH = 0.78;
    private static final double DEFAULT_LOW = 0.45;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AssistantRuntimeConfigService runtimeConfigService;

    @MockitoBean
    private RuntimeConfigClient runtimeConfigClient;

    @MockitoBean
    private ChatModelClient chatModelClient;

    @MockitoSpyBean
    private RetrievalService retrievalService;

    private MockMvc mockMvc;
    private final List<Long> createdDocumentIds = new ArrayList<>();
    private final List<String> createdConversationIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        setRetrievalConfig(DEFAULT_MIN_RECALL_COUNT, DEFAULT_HIGH, DEFAULT_LOW);
    }

    @AfterEach
    void cleanUp() {
        for (Long documentId : createdDocumentIds) {
            jdbcTemplate.update("delete from kb_chunk where document_id = ?", documentId);
            jdbcTemplate.update("delete from kb_document where id = ?", documentId);
        }
        createdDocumentIds.clear();
        for (String conversationId : createdConversationIds) {
            jdbcTemplate.update("""
                    delete from qa_citation where message_id in
                        (select message_id from qa_message where conversation_id = ?)
                    """, conversationId);
            jdbcTemplate.update("delete from qa_gate_log where conversation_id = ?", conversationId);
            jdbcTemplate.update("delete from qa_message where conversation_id = ?", conversationId);
            jdbcTemplate.update("delete from qa_conversation where conversation_id = ?", conversationId);
        }
        createdConversationIds.clear();
        setRetrievalConfig(DEFAULT_MIN_RECALL_COUNT, DEFAULT_HIGH, DEFAULT_LOW);
    }

    @Test
    void shouldAnswerGroundedAndPersistGateAndCitation() throws Exception {
        String token = "自动配置" + uniqueSuffix();
        String title = "Spring Boot 自动配置 " + token;
        long documentId = insertDocument(title);
        String content = "Spring Boot 的" + token + "通过条件注解实现。";
        long firstChunkId = insertChunk(documentId, 0, "自动配置", content);
        insertChunk(documentId, 1, "自动配置", content + "（二）");
        insertChunk(documentId, 2, "自动配置", content + "（三）");
        String question = token;
        String user = uniqueUser();
        when(chatModelClient.complete(anyString(), eq(question)))
                .thenReturn(new ChatModelResult(
                        "自动配置通过条件注解实现 [1]。", 123, 45, "deepseek-flash"));

        MvcResult result = postChat(user, question);
        String body = result.getResponse().getContentAsString();

        assertEquals("SUCCESS", JsonPath.read(body, "$.status"));
        assertEquals("grounded", JsonPath.read(body, "$.answerMode"));
        assertEquals("自动配置通过条件注解实现 [1]。", JsonPath.read(body, "$.answer"));
        assertEquals("ABOVE_HIGH", JsonPath.read(body, "$.gate.reason"));
        assertEquals("threshold", JsonPath.read(body, "$.gate.decidedBy"));
        assertEquals(123, ((Number) JsonPath.read(body, "$.usage.inputTokens")).intValue());
        assertEquals(45, ((Number) JsonPath.read(body, "$.usage.outputTokens")).intValue());
        assertEquals("deepseek-flash", JsonPath.read(body, "$.modelId"));
        assertNotNull(JsonPath.read(body, "$.latency.totalMs"));
        assertNull(JsonPath.read(body, "$.error"));
        assertEquals(List.of(), JsonPath.read(body, "$.followUpSuggestions"));
        assertEquals(1, ((List<?>) JsonPath.read(body, "$.citations")).size());
        assertEquals(1, ((Number) JsonPath.read(body, "$.citations[0].index")).intValue());
        assertEquals(firstChunkId, ((Number) JsonPath.read(body, "$.citations[0].chunkId")).longValue());
        assertEquals(title, JsonPath.read(body, "$.citations[0].documentTitle"));
        assertEquals("https://example.test/chat-flow", JsonPath.read(body, "$.citations[0].sourceUrl"));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatModelClient).complete(promptCaptor.capture(), eq(question));
        assertTrue(promptCaptor.getValue().contains("[1]"));
        assertTrue(promptCaptor.getValue().contains(title));

        String conversationId = JsonPath.read(body, "$.conversationId");
        String assistantMessageId = JsonPath.read(body, "$.assistantMessageId");
        assertEquals("grounded", jdbcTemplate.queryForObject(
                "select answer_mode from qa_message where conversation_id = ? and role = 'user'",
                String.class, conversationId));
        assertEquals("grounded", jdbcTemplate.queryForObject(
                "select answer_mode from qa_message where conversation_id = ? and role = 'assistant'",
                String.class, conversationId));
        assertEquals("SUCCESS", jdbcTemplate.queryForObject(
                "select status from qa_message where message_id = ?", String.class, assistantMessageId));
        assertEquals(123, jdbcTemplate.queryForObject(
                "select input_tokens from qa_message where message_id = ?", Integer.class, assistantMessageId));
        assertEquals(45, jdbcTemplate.queryForObject(
                "select output_tokens from qa_message where message_id = ?", Integer.class, assistantMessageId));
        assertEquals("ABOVE_HIGH", jdbcTemplate.queryForObject(
                "select gate_reason from qa_message where message_id = ?", String.class, assistantMessageId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "select count(1) from qa_citation where message_id = ? and citation_index = 1",
                Integer.class, assistantMessageId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "select count(1) from qa_gate_log where conversation_id = ? and mode = 'grounded'"
                        + " and decided_by = 'threshold'", Integer.class, conversationId));
        assertEquals(3, jdbcTemplate.queryForObject(
                "select recall_count from qa_gate_log where conversation_id = ?", Integer.class, conversationId));
        assertEquals(3, jdbcTemplate.queryForObject(
                "select jsonb_array_length(top_scores) from qa_gate_log where conversation_id = ?",
                Integer.class, conversationId));
        assertEquals(64, jdbcTemplate.queryForObject(
                "select length(question_hash) from qa_gate_log where conversation_id = ?",
                Integer.class, conversationId));

        mockMvc.perform(get("/api/assistant/conversations/{conversationId}/messages", conversationId)
                        .header(USER_HEADER, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].answerMode").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.messages[1].answerMode").value("grounded"))
                .andExpect(jsonPath("$.messages[1].citations[0].index").value(1))
                .andExpect(jsonPath("$.messages[1].citations[0].documentTitle").value(title));
    }

    @Test
    void shouldUseHybridForGrayZoneScore() throws Exception {
        String suffix = uniqueSuffix();
        long documentId = insertDocument("Spring Boot 自动配置原理");
        insertChunk(documentId, 0, "自动配置",
                "Spring Boot 的自动配置通过条件注解实现，能按需生效。" + suffix);
        String question = "Spring Boot 的自动配置为什么能按需生效？";
        when(chatModelClient.complete(anyString(), eq(question))).thenReturn(new ChatModelResult(
                "片段结论 [1]。\n\n补充说明（未经文档验证）\n这是模型补充。",
                40, 20, "deepseek-flash"));

        MvcResult result = postChat(uniqueUser(), question);
        String body = result.getResponse().getContentAsString();

        assertEquals("SUCCESS", JsonPath.read(body, "$.status"));
        assertEquals("hybrid", JsonPath.read(body, "$.answerMode"));
        assertEquals("GRAY_ZONE", JsonPath.read(body, "$.gate.reason"));
        double gateScore = ((Number) JsonPath.read(body, "$.gate.score")).doubleValue();
        assertTrue(gateScore >= DEFAULT_LOW && gateScore < DEFAULT_HIGH);
        assertEquals(1, ((List<?>) JsonPath.read(body, "$.citations")).size());
        assertEquals(1, ((Number) JsonPath.read(body, "$.citations[0].index")).intValue());
    }

    @Test
    void shouldReturnGeneralWhenThereAreNoCandidates() throws Exception {
        String question = uniqueToken();
        when(chatModelClient.complete(anyString(), anyString())).thenReturn(new ChatModelResult(
                "这是通用回答。\n⚠️ 以上内容未引用知识库文档，仅供参考。",
                10, 5, "deepseek-flash"));

        MvcResult result = postChat(uniqueUser(), question);
        String body = result.getResponse().getContentAsString();

        assertEquals("SUCCESS", JsonPath.read(body, "$.status"));
        assertEquals("general", JsonPath.read(body, "$.answerMode"));
        assertEquals("NO_CANDIDATE", JsonPath.read(body, "$.gate.reason"));
        assertNull(JsonPath.read(body, "$.gate.score"));
        assertEquals(List.of(), JsonPath.read(body, "$.citations"));
        assertEquals(List.of(), JsonPath.read(body, "$.followUpSuggestions"));
        assertNull(JsonPath.read(body, "$.error"));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatModelClient).complete(promptCaptor.capture(), eq(question));
        String systemPrompt = promptCaptor.getValue();
        assertTrue(systemPrompt.contains("general"));
        assertFalse(systemPrompt.contains("[1]"));
    }

    @Test
    void shouldReturnGeneralWhenScoreIsBelowLowThreshold() throws Exception {
        String suffix = uniqueSuffix();
        long documentId = insertDocument("Spring Boot 自动配置原理");
        insertChunk(documentId, 0, "自动配置",
                "Spring Boot 的自动配置通过条件注解实现，能按需生效。" + suffix);
        setRetrievalConfig(DEFAULT_MIN_RECALL_COUNT, 0.99, 0.90);
        when(chatModelClient.complete(anyString(), anyString())).thenReturn(new ChatModelResult(
                "这是通用回答。\n⚠️ 以上内容未引用知识库文档，仅供参考。",
                10, 5, "deepseek-flash"));

        MvcResult result = postChat(uniqueUser(), "Spring Boot 的自动配置为什么能按需生效？");
        String body = result.getResponse().getContentAsString();

        assertEquals("general", JsonPath.read(body, "$.answerMode"));
        assertEquals("BELOW_LOW", JsonPath.read(body, "$.gate.reason"));
        assertTrue(((Number) JsonPath.read(body, "$.gate.score")).doubleValue() < 0.90);
        assertEquals(List.of(), JsonPath.read(body, "$.citations"));
    }

    @Test
    void shouldRefuseAndUseConfiguredRefusedTemplate() throws Exception {
        String question = uniqueToken();
        String refusedTemplate = runtimeConfigService.getSnapshot().prompt().refusedTemplate();
        when(chatModelClient.complete(anyString(), anyString())).thenReturn(new ChatModelResult(
                "REFUSED||我可以继续回答 Java 后端相关问题。", 50, 20, "deepseek-flash"));

        String user = uniqueUser();
        MvcResult result = postChat(user, question);
        String body = result.getResponse().getContentAsString();

        assertEquals("REFUSED", JsonPath.read(body, "$.status"));
        assertEquals("refused", JsonPath.read(body, "$.answerMode"));
        assertEquals(refusedTemplate, JsonPath.read(body, "$.answer"));
        assertFalse(((String) JsonPath.read(body, "$.answer")).contains("REFUSED||"));
        assertEquals(List.of(), JsonPath.read(body, "$.citations"));
        assertEquals("model", JsonPath.read(body, "$.gate.decidedBy"));
        assertEquals("DOMAIN_REFUSED", JsonPath.read(body, "$.gate.reason"));

        String conversationId = JsonPath.read(body, "$.conversationId");
        assertEquals(1, jdbcTemplate.queryForObject(
                "select count(1) from qa_gate_log where conversation_id = ? and mode = 'refused'"
                        + " and decided_by = 'model'", Integer.class, conversationId));
    }

    @Test
    void shouldStripInvalidCitationsAndDowngradeGroundedWithoutCitations() throws Exception {
        String token = "自动配置" + uniqueSuffix();
        long documentId = insertDocument("Spring Boot 自动配置 " + token);
        String content = "Spring Boot 的" + token + "通过条件注解实现。";
        insertChunk(documentId, 0, "自动配置", content);
        insertChunk(documentId, 1, "自动配置", content + "（二）");
        insertChunk(documentId, 2, "自动配置", content + "（三）");
        String question = token;
        when(chatModelClient.complete(anyString(), eq(question))).thenReturn(
                new ChatModelResult("说明 [1]，越界 [9] 应被剥离。", 10, 5, "deepseek-flash"),
                new ChatModelResult("这段回答没有合法引用。", 10, 5, "deepseek-flash"));

        String firstBody = postChat(uniqueUser(), question).getResponse().getContentAsString();
        String firstAnswer = JsonPath.read(firstBody, "$.answer");
        assertTrue(firstAnswer.contains("[1]"));
        assertFalse(firstAnswer.contains("[9]"));
        assertEquals(List.of(1), JsonPath.read(firstBody, "$.citations[*].index"));

        MvcResult second = postChat(uniqueUser(), question);
        String secondBody = second.getResponse().getContentAsString();
        assertEquals("SUCCESS", JsonPath.read(secondBody, "$.status"));
        assertEquals("hybrid", JsonPath.read(secondBody, "$.answerMode"));
        assertEquals("CITATION_MISSING", JsonPath.read(secondBody, "$.gate.reason"));
        assertEquals(List.of(), JsonPath.read(secondBody, "$.citations"));
        String secondConversationId = JsonPath.read(secondBody, "$.conversationId");
        assertEquals("hybrid", jdbcTemplate.queryForObject(
                "select answer_mode from qa_message where conversation_id = ? and role = 'assistant'",
                String.class, secondConversationId));
        assertEquals("hybrid", jdbcTemplate.queryForObject(
                "select answer_mode from qa_message where conversation_id = ? and role = 'user'",
                String.class, secondConversationId));
        assertEquals("CITATION_MISSING", jdbcTemplate.queryForObject(
                "select gate_reason from qa_message where conversation_id = ? and role = 'assistant'",
                String.class, secondConversationId));
        assertEquals("grounded", jdbcTemplate.queryForObject(
                "select mode from qa_gate_log where conversation_id = ?", String.class, secondConversationId));
    }

    @Test
    void shouldProtectLowRecallAndApplyUpdatedThresholdsOnNextCall() throws Exception {
        String token = "自动配置" + uniqueSuffix();
        long documentId = insertDocument("Spring Boot 自动配置 " + token);
        String content = "Spring Boot 的" + token + "通过条件注解实现。";
        insertChunk(documentId, 0, "自动配置", content);
        insertChunk(documentId, 1, "自动配置", content + "（二）");
        insertChunk(documentId, 2, "自动配置", content + "（三）");
        String question = token;
        when(chatModelClient.complete(anyString(), anyString())).thenReturn(
                new ChatModelResult("依据 [1]。", 10, 5, "deepseek-flash"));

        setRetrievalConfig(5, DEFAULT_HIGH, DEFAULT_LOW);
        String lowRecallBody = postChat(uniqueUser(), question).getResponse().getContentAsString();
        assertEquals("hybrid", JsonPath.read(lowRecallBody, "$.answerMode"));
        assertEquals("LOW_RECALL_COUNT", JsonPath.read(lowRecallBody, "$.gate.reason"));

        setRetrievalConfig(DEFAULT_MIN_RECALL_COUNT, 1.01, DEFAULT_LOW);
        String highThresholdBody = postChat(uniqueUser(), question).getResponse().getContentAsString();
        assertEquals("hybrid", JsonPath.read(highThresholdBody, "$.answerMode"));
        assertEquals("GRAY_ZONE", JsonPath.read(highThresholdBody, "$.gate.reason"));

        setRetrievalConfig(DEFAULT_MIN_RECALL_COUNT, DEFAULT_HIGH, DEFAULT_LOW);
        String restoredBody = postChat(uniqueUser(), question).getResponse().getContentAsString();
        assertEquals("grounded", JsonPath.read(restoredBody, "$.answerMode"));
        assertEquals("ABOVE_HIGH", JsonPath.read(restoredBody, "$.gate.reason"));
    }

    @Test
    void shouldPersistFailedAnswerWhenModelCallFails() throws Exception {
        String question = uniqueToken();
        when(chatModelClient.complete(anyString(), anyString()))
                .thenThrow(new ChatModelException("MODEL_TIMEOUT", "模型响应超时，请稍后重试"));

        MvcResult result = postChat(uniqueUser(), question);
        String body = result.getResponse().getContentAsString();

        assertEquals("FAILED", JsonPath.read(body, "$.status"));
        assertEquals("general", JsonPath.read(body, "$.answerMode"));
        assertEquals("", JsonPath.read(body, "$.answer"));
        assertEquals(List.of(), JsonPath.read(body, "$.citations"));
        assertNull(JsonPath.read(body, "$.usage"));
        assertEquals("MODEL_TIMEOUT", JsonPath.read(body, "$.error.code"));
        assertEquals("模型响应超时，请稍后重试", JsonPath.read(body, "$.error.message"));
        assertEquals("NO_CANDIDATE", JsonPath.read(body, "$.gate.reason"));

        String conversationId = JsonPath.read(body, "$.conversationId");
        assertEquals("FAILED", jdbcTemplate.queryForObject(
                "select status from qa_message where conversation_id = ? and role = 'assistant'",
                String.class, conversationId));
        assertEquals("模型响应超时，请稍后重试", jdbcTemplate.queryForObject(
                "select content from qa_message where conversation_id = ? and role = 'assistant'",
                String.class, conversationId));
        assertEquals("general", jdbcTemplate.queryForObject(
                "select answer_mode from qa_message where conversation_id = ? and role = 'assistant'",
                String.class, conversationId));
        assertEquals(2, jdbcTemplate.queryForObject(
                "select count(1) from qa_message where conversation_id = ?", Integer.class, conversationId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "select count(1) from qa_gate_log where conversation_id = ?", Integer.class, conversationId));
    }

    @Test
    void shouldFallbackToGeneralWhenRetrievalFails() throws Exception {
        doThrow(new RuntimeException("database unavailable"))
                .when(retrievalService).searchByKeyword(anyString());
        when(chatModelClient.complete(anyString(), anyString()))
                .thenReturn(new ChatModelResult("通用回答", 11, 7, "deepseek-flash"));

        MvcResult result = postChat(uniqueUser(), "检索失败" + uniqueSuffix());
        String body = result.getResponse().getContentAsString();

        assertEquals("SUCCESS", JsonPath.read(body, "$.status"));
        assertEquals("通用回答", JsonPath.read(body, "$.answer"));
        assertEquals("general", JsonPath.read(body, "$.answerMode"));
        assertEquals("fallback", JsonPath.read(body, "$.gate.decidedBy"));
        assertEquals("RETRIEVAL_UNAVAILABLE", JsonPath.read(body, "$.gate.reason"));
        assertNull(JsonPath.read(body, "$.gate.score"));

        String conversationId = JsonPath.read(body, "$.conversationId");
        assertEquals("general", jdbcTemplate.queryForObject(
                "select mode from qa_gate_log where conversation_id = ?", String.class, conversationId));
        assertEquals("fallback", jdbcTemplate.queryForObject(
                "select decided_by from qa_gate_log where conversation_id = ?", String.class, conversationId));
        assertEquals(0, jdbcTemplate.queryForObject(
                "select recall_count from qa_gate_log where conversation_id = ?", Integer.class, conversationId));
    }

    private void setRetrievalConfig(int minRecallCount, double high, double low) {
        RuntimeConfigSnapshot current = runtimeConfigService.getSnapshot();
        RuntimeConfigSnapshot.RetrievalConfig retrieval = current.retrieval();
        RuntimeConfigSnapshot updated = new RuntimeConfigSnapshot(
                current.model(),
                new RuntimeConfigSnapshot.RetrievalConfig(
                        retrieval.keywordTopK(),
                        retrieval.semanticTopK(),
                        retrieval.hybridWeight(),
                        retrieval.similarityThreshold(),
                        minRecallCount,
                        high,
                        low),
                current.prompt(),
                current.system());
        when(runtimeConfigClient.fetch()).thenReturn(Optional.of(updated));
        runtimeConfigService.refresh();
    }

    private MvcResult postChat(String user, String question) throws Exception {
        String escaped = question.replace("\\", "\\\\").replace("\"", "\\\"");
        MvcResult result = mockMvc.perform(post("/api/assistant/chat")
                        .header(USER_HEADER, user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + escaped + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        createdConversationIds.add(JsonPath.read(result.getResponse().getContentAsString(), "$.conversationId"));
        return result;
    }

    private long insertDocument(String title) {
        String docKey = "chat-test-" + uniqueToken();
        Long id = jdbcTemplate.queryForObject("""
                insert into kb_document(doc_key, title, tech_category, source_type, source_url, status)
                values (?, ?, 'test', 'manual', ?, 'READY')
                returning id
                """, Long.class, docKey, title, "https://example.test/chat-flow");
        createdDocumentIds.add(id);
        return id;
    }

    private long insertChunk(long documentId, int chunkIndex, String sectionTitle, String content) {
        Long id = jdbcTemplate.queryForObject("""
                insert into kb_chunk(document_id, chunk_index, section_title, content, char_count, content_tsv)
                values (?, ?, ?, ?, ?, to_tsvector('simple', ?))
                returning id
                """, Long.class, documentId, chunkIndex, sectionTitle, content, content.length(), content);
        return id;
    }

    private static String uniqueUser() {
        return "student-" + UUID.randomUUID();
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String uniqueToken() {
        return "chatflow" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }
}
