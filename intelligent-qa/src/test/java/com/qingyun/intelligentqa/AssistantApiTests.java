package com.qingyun.intelligentqa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
    void shouldPersistChatMessagesCitationsAndSuggestions() throws Exception {
        String user = uniqueUser();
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
                .andExpect(jsonPath("$.status").value("PENDING_IMPLEMENTATION"))
                .andExpect(jsonPath("$.runtimeConfig").doesNotExist())
                .andExpect(jsonPath("$.citations[0].documentTitle").exists())
                .andReturn();

        String conversationId = JsonPath.read(result.getResponse().getContentAsString(), "$.conversationId");

        mockMvc.perform(get("/api/assistant/conversations/{conversationId}/messages", conversationId)
                        .header(USER_HEADER, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversationId))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[1].role").value("assistant"))
                .andExpect(jsonPath("$.messages[1].followUpSuggestions[0]").exists())
                .andExpect(jsonPath("$.messages[1].citations[0].sourceUrl").exists());

        Integer messageCount = jdbcTemplate.queryForObject(
                "select count(1) from qa_message where conversation_id = ? and deleted_at is null",
                Integer.class, conversationId);
        Integer citationCount = jdbcTemplate.queryForObject("""
                        select count(1) from qa_citation c
                        join qa_message m on m.message_id = c.message_id
                        where m.conversation_id = ? and m.role = 'assistant'
                        """, Integer.class, conversationId);
        assertEquals(2, messageCount);
        assertNotNull(citationCount);
        assertTrue(citationCount > 0);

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
