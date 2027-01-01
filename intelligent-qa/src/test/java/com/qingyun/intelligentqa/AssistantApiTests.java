package com.qingyun.intelligentqa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.qingyun.intelligentqa.llm.ChatModelClient;
import com.qingyun.intelligentqa.llm.ChatModelResult;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = {
        "app.internal.token=",
        "app.runtime-config.refresh-interval-ms=3600000"
})
class AssistantApiTests {

    private static final String USER_HEADER = "X-Portal-User";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ChatModelClient chatModelClient;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void shouldExposeRuntimeConfig() throws Exception {
        mockMvc.perform(get("/api/assistant/runtime-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("local"))
                .andExpect(jsonPath("$.model.modelId").value("deepseek-flash"))
                .andExpect(jsonPath("$.model.apiKeyConfigured").value(false))
                .andExpect(jsonPath("$.retrieval.keywordTopK").value(10))
                .andExpect(jsonPath("$.retrieval.gateHighThreshold").value(0.78))
                .andExpect(jsonPath("$.retrieval.gateLowThreshold").value(0.45))
                .andExpect(jsonPath("$.prompt.groundedTemplate").exists())
                .andExpect(jsonPath("$.prompt.referenceEnabled").doesNotExist());
    }

    @Test
    void shouldCreateConversationAndListByUser() throws Exception {
        String user = uniqueUser();
        MvcResult result = mockMvc.perform(post("/api/assistant/conversations")
                        .header(USER_HEADER, user))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conversationId").exists())
                .andExpect(jsonPath("$.title").value("新对话"))
                .andReturn();
        String conversationId = JsonPath.read(result.getResponse().getContentAsString(), "$.conversationId");

        mockMvc.perform(get("/api/assistant/conversations")
                        .header(USER_HEADER, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].conversationId").value(conversationId))
                .andExpect(jsonPath("$[0].lastPreview").value("等待你的第一条问题"));

        Integer stored = jdbcTemplate.queryForObject(
                "select count(1) from qa_conversation where conversation_id = ? and user_id = ? and deleted_at is null",
                Integer.class, conversationId, user);
        assertEquals(1, stored);
    }

    @Test
    void shouldPersistGeneralChatMessagesAndGateLog() throws Exception {
        String user = uniqueUser();
        when(chatModelClient.complete(anyString(), anyString()))
                .thenReturn(new ChatModelResult(
                        "这是通用回答。\n⚠️ 以上内容未引用知识库文档，仅供参考。", 77, 11, "deepseek-flash"));
        MvcResult result = mockMvc.perform(post("/api/assistant/chat")
                        .header(USER_HEADER, user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "message": "Spring Boot 的自动配置为什么可以按需生效？"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").exists())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.answerMode").value("general"))
                .andExpect(jsonPath("$.answer").value(containsString("未引用知识库")))
                .andExpect(jsonPath("$.citations").isEmpty())
                .andExpect(jsonPath("$.followUpSuggestions").isEmpty())
                .andExpect(jsonPath("$.gate.reason").value("NO_CANDIDATE"))
                .andExpect(jsonPath("$.usage.inputTokens").value(77))
                .andExpect(jsonPath("$.usage.outputTokens").value(11))
                .andExpect(jsonPath("$.runtimeConfig").doesNotExist())
                .andReturn();

        String conversationId = JsonPath.read(result.getResponse().getContentAsString(), "$.conversationId");

        mockMvc.perform(get("/api/assistant/conversations/{conversationId}/messages", conversationId)
                        .header(USER_HEADER, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversationId))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[1].role").value("assistant"))
                .andExpect(jsonPath("$.messages[1].answerMode").value("general"))
                .andExpect(jsonPath("$.messages[1].followUpSuggestions").isEmpty())
                .andExpect(jsonPath("$.messages[1].citations").isEmpty());

        Integer messageCount = jdbcTemplate.queryForObject(
                "select count(1) from qa_message where conversation_id = ? and deleted_at is null",
                Integer.class, conversationId);
        String assistantMessageId = JsonPath.read(result.getResponse().getContentAsString(), "$.assistantMessageId");
        Integer citationCount = jdbcTemplate.queryForObject(
                "select count(1) from qa_citation where message_id = ?", Integer.class,
                assistantMessageId);
        assertEquals(2, messageCount);
        assertEquals(0, citationCount);
        Integer gateLogCount = jdbcTemplate.queryForObject(
                "select count(1) from qa_gate_log where conversation_id = ?", Integer.class, conversationId);
        assertEquals(1, gateLogCount);

        mockMvc.perform(get("/api/assistant/conversations/{conversationId}/messages", conversationId)
                        .header(USER_HEADER, uniqueUser()))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldSoftDeleteConversationAndItsMessages() throws Exception {
        String user = uniqueUser();
        MvcResult created = mockMvc.perform(post("/api/assistant/conversations")
                        .header(USER_HEADER, user))
                .andExpect(status().isCreated())
                .andReturn();
        String conversationId = JsonPath.read(created.getResponse().getContentAsString(), "$.conversationId");

        mockMvc.perform(delete("/api/assistant/conversations/{conversationId}", conversationId)
                        .header(USER_HEADER, user))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/assistant/conversations").header(USER_HEADER, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.conversationId == '" + conversationId + "')]").isEmpty());
        mockMvc.perform(get("/api/assistant/conversations/{conversationId}/messages", conversationId)
                        .header(USER_HEADER, user))
                .andExpect(status().isNotFound());

        Integer deleted = jdbcTemplate.queryForObject(
                "select count(1) from qa_conversation where conversation_id = ? and deleted_at is not null",
                Integer.class, conversationId);
        assertEquals(1, deleted);
    }

    private String uniqueUser() {
        return "student-" + UUID.randomUUID();
    }
}
