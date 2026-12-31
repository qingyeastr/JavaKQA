package com.qingyun.systemconfig;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.qingyun.systemconfig.config.InternalTokenFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = "app.internal.token=test-internal-token")
class InternalRuntimeConfigApiTests {

    private static final String TOKEN_HEADER = "X-Internal-Token";
    private static final String TEST_TOKEN = "test-internal-token";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private InternalTokenFilter internalTokenFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(internalTokenFilter)
                .build();
    }

    @Test
    void shouldRejectInternalRuntimeConfigWithoutToken() throws Exception {
        mockMvc.perform(get("/api/internal/assistant-runtime-config"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectInternalRuntimeConfigWithWrongToken() throws Exception {
        mockMvc.perform(get("/api/internal/assistant-runtime-config")
                        .header(TOKEN_HEADER, "wrong-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldExposeRuntimeConfigSnapshotWithValidToken() throws Exception {
        mockMvc.perform(get("/api/internal/assistant-runtime-config")
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model.modelId").exists())
                .andExpect(jsonPath("$.model.apiKey").exists())
                .andExpect(jsonPath("$.model.thinkingEnabled").value(false))
                .andExpect(jsonPath("$.model.maxOutputTokens").value(1024))
                .andExpect(jsonPath("$.model.temperature").value(0.3))
                .andExpect(jsonPath("$.model.embeddingModelName").value("bge-m3"))
                .andExpect(jsonPath("$.model.embeddingDimension").value(1024))
                .andExpect(jsonPath("$.retrieval.gateHighThreshold").value(0.78))
                .andExpect(jsonPath("$.retrieval.gateLowThreshold").value(0.45))
                .andExpect(jsonPath("$.prompt.groundedTemplate").exists())
                .andExpect(jsonPath("$.prompt.hybridTemplate").exists())
                .andExpect(jsonPath("$.prompt.generalTemplate").exists())
                .andExpect(jsonPath("$.prompt.refusedTemplate").exists())
                .andExpect(jsonPath("$.system.knowledgeUploadEnabled").exists())
                .andExpect(jsonPath("$.retrieval.rerankEnabled").doesNotExist())
                .andExpect(jsonPath("$.prompt.queryRewriteEnabled").doesNotExist())
                .andExpect(jsonPath("$.prompt.referenceEnabled").doesNotExist())
                .andExpect(jsonPath("$.system.sensitiveFilterEnabled").doesNotExist());
    }
}
