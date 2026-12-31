package com.qingyun.intelligentqa;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.qingyun.intelligentqa.config.InternalAdminTokenFilter;
import com.qingyun.intelligentqa.kb.KbChunkRepository;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = {
        "app.internal.token=test-internal-token",
        "app.kb.upload-dir=target/test-kb",
        "app.runtime-config.refresh-interval-ms=3600000",
        "app.runtime-config.base-url=http://127.0.0.1:1"
})
class KnowledgeBaseApiTests {

    private static final String TOKEN_HEADER = "X-Internal-Token";
    private static final String TEST_TOKEN = "test-internal-token";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private InternalAdminTokenFilter adminTokenFilter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private KbChunkRepository chunkRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(adminTokenFilter)
                .build();
    }

    @AfterEach
    void resetChunkRepositorySpy() {
        reset(chunkRepository);
    }

    @Test
    void shouldRequireInternalTokenForAdminKnowledgeApi() throws Exception {
        mockMvc.perform(get("/api/admin/kb/documents"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/kb/documents")
                        .header(TOKEN_HEADER, "wrong-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldUploadSliceListReindexAndSoftDeleteDocument() throws Exception {
        String suffix = UUID.randomUUID().toString();
        byte[] content = ("""
                # Spring Boot 自动配置 %s
                Spring Boot 通过条件注解决定是否注册 Bean。

                ## 条件注解 %s
                常用注解包括 @ConditionalOnClass、@ConditionalOnProperty。
                """.formatted(suffix, suffix)).getBytes(StandardCharsets.UTF_8);

        MvcResult uploadResult = mockMvc.perform(multipart("/api/admin/kb/documents")
                        .file(new MockMultipartFile("file", "auto-config.md", "text/markdown", content))
                        .param("title", "Spring Boot 自动配置 " + suffix)
                        .param("category", "spring-boot")
                        .param("sourceUrl",
                                "https://docs.spring.io/spring-boot/reference/features/"
                                        + "developing-auto-configuration.html")
                        .header(TOKEN_HEADER, TEST_TOKEN)
                        .header("X-Admin-Username", "admin")
                        .header("X-Admin-User-Id", "1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.chunkCount").value(2))
                .andExpect(jsonPath("$.techCategory").value("spring-boot"))
                .andReturn();

        long id = ((Number) JsonPath.read(uploadResult.getResponse().getContentAsString(), "$.id")).longValue();

        mockMvc.perform(get("/api/admin/kb/documents")
                        .param("q", suffix)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id));

        mockMvc.perform(get("/api/admin/kb/documents/{id}/chunks", id)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].chunkIndex").value(0))
                .andExpect(jsonPath("$.items[1].sectionTitle").value("条件注解 " + suffix))
                .andExpect(jsonPath("$.items[1].content").value(containsString("@ConditionalOnClass")));

        String taskType = jdbcTemplate.queryForObject(
                "select task_type from kb_ingest_task where document_id = ? order by id desc limit 1",
                String.class, id);
        assertEquals("PARSE", taskType);

        mockMvc.perform(multipart("/api/admin/kb/documents")
                        .file(new MockMultipartFile("file", "auto-config.md", "text/markdown", content))
                        .param("title", "重复文档 " + suffix)
                        .param("category", "spring-boot")
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isConflict());

        jdbcTemplate.update("update kb_chunk set content = 'broken' where document_id = ?", id);
        mockMvc.perform(post("/api/admin/kb/documents/{id}/reindex", id)
                        .header(TOKEN_HEADER, TEST_TOKEN)
                        .header("X-Admin-User-Id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.chunkCount").value(2));

        mockMvc.perform(get("/api/admin/kb/documents/{id}/chunks", id)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].content").value(containsString("Spring Boot 通过条件注解")));

        String reindexType = jdbcTemplate.queryForObject(
                "select task_type from kb_ingest_task where document_id = ? order by id desc limit 1",
                String.class, id);
        assertEquals("REINDEX", reindexType);

        mockMvc.perform(delete("/api/admin/kb/documents/{id}", id)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/admin/kb/documents/{id}", id)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/kb/documents")
                        .param("q", suffix)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        Integer deletedChunks = jdbcTemplate.queryForObject(
                "select count(1) from kb_chunk where document_id = ? and deleted_at is not null", Integer.class, id);
        assertTrue(deletedChunks != null && deletedChunks > 0);
    }

    @Test
    void shouldRejectUnsupportedFileType() throws Exception {
        byte[] content = ("pdf-like-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(multipart("/api/admin/kb/documents")
                        .file(new MockMultipartFile("file", "manual.pdf", "application/pdf", content))
                        .param("title", "PDF 文档")
                        .param("category", "other")
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectSourceUrlWithUnsupportedScheme() throws Exception {
        byte[] content = ("# 链接校验 " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(multipart("/api/admin/kb/documents")
                        .file(new MockMultipartFile("file", "unsafe-link.md", "text/markdown", content))
                        .param("title", "链接校验 " + UUID.randomUUID())
                        .param("category", "other")
                        .param("sourceUrl", "javascript:alert(1)")
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRollbackChunksWhenReindexFailsMidway() throws Exception {
        String suffix = UUID.randomUUID().toString();
        byte[] content = ("""
                # 回滚测试 %s
                第一段。

                ## 第二节 %s
                第二段。
                """.formatted(suffix, suffix)).getBytes(StandardCharsets.UTF_8);

        MvcResult uploadResult = mockMvc.perform(multipart("/api/admin/kb/documents")
                        .file(new MockMultipartFile("file", "rollback.md", "text/markdown", content))
                        .param("title", "回滚测试 " + suffix)
                        .param("category", "other")
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"))
                .andReturn();
        long id = ((Number) JsonPath.read(uploadResult.getResponse().getContentAsString(), "$.id")).longValue();
        String originalChunks = jdbcTemplate.queryForObject(
                "select string_agg(content, '|' order by chunk_index) from kb_chunk where document_id = ?",
                String.class, id);

        doAnswer(invocation -> {
            Integer chunkIndex = invocation.getArgument(1);
            if (chunkIndex != null && chunkIndex == 1) {
                throw new IllegalStateException("测试注入的切片写入失败");
            }
            return invocation.callRealMethod();
        }).when(chunkRepository).insert(anyLong(), anyInt(), any(), any(), any());

        mockMvc.perform(post("/api/admin/kb/documents/{id}/reindex", id)
                        .header(TOKEN_HEADER, TEST_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        String chunksAfterFailure = jdbcTemplate.queryForObject(
                "select string_agg(content, '|' order by chunk_index) from kb_chunk where document_id = ?",
                String.class, id);
        assertEquals(originalChunks, chunksAfterFailure);
    }
}
