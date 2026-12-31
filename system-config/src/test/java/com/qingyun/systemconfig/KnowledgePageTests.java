package com.qingyun.systemconfig;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.qingyun.systemconfig.knowledge.KbChunkPage;
import com.qingyun.systemconfig.knowledge.KbChunkView;
import com.qingyun.systemconfig.knowledge.KbDocumentPage;
import com.qingyun.systemconfig.knowledge.KbDocumentView;
import com.qingyun.systemconfig.knowledge.KnowledgeAdminClient;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class KnowledgePageTests {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @MockitoBean
    private KnowledgeAdminClient knowledgeAdminClient;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void shouldRequireAdminLoginForKnowledgePage() throws Exception {
        mockMvc.perform(get("/knowledge"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void shouldRenderKnowledgeListPage() throws Exception {
        when(knowledgeAdminClient.listDocuments(anyInt(), anyInt(), any(), any(), any()))
                .thenReturn(new KbDocumentPage(List.of(sampleDocument(42L, "Spring Boot 自动配置")), 1, 1, 10));

        mockMvc.perform(get("/knowledge").session(loginSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("知识库管理")))
                .andExpect(content().string(containsString("上传并解析")))
                .andExpect(content().string(containsString("Spring Boot 自动配置")));
    }

    @Test
    void shouldRenderDocumentDetailWithChunks() throws Exception {
        KbDocumentView document = sampleDocument(42L, "Spring Boot 自动配置");
        when(knowledgeAdminClient.getDocument(42L)).thenReturn(document);
        when(knowledgeAdminClient.listChunks(42L, 1, 10)).thenReturn(new KbChunkPage(
                List.of(new KbChunkView(7L, 42L, 0, "条件注解", "常用注解包括 @ConditionalOnClass、@ConditionalOnProperty。",
                        34, LocalDateTime.now())),
                1, 1, 10));

        mockMvc.perform(get("/knowledge/42").session(loginSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Spring Boot 自动配置")))
                .andExpect(content().string(containsString("条件注解")))
                .andExpect(content().string(containsString("@ConditionalOnClass")))
                .andExpect(content().string(containsString("重建索引")));
    }

    @Test
    void shouldForwardUploadToKnowledgeAdminClient() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String title = "上传测试 " + suffix;
        when(knowledgeAdminClient.upload(
                any(), eq(title), eq("spring-boot"), eq("https://docs.spring.io/"), any(), any()))
                .thenReturn(sampleDocument(77L, title));

        MockMultipartFile file = new MockMultipartFile(
                "file", "test.md", "text/markdown", ("# " + title).getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/knowledge/upload")
                        .file(file)
                        .param("title", title)
                        .param("category", "spring-boot")
                        .param("sourceUrl", "https://docs.spring.io/")
                        .session(loginSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/knowledge/77"));

        verify(knowledgeAdminClient).upload(
                any(), eq(title), eq("spring-boot"), eq("https://docs.spring.io/"), any(), eq("admin"));
    }

    private MockHttpSession loginSession() throws Exception {
        MvcResult result = mockMvc.perform(post("/login")
                        .param("username", "admin")
                        .param("password", "123456"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private KbDocumentView sampleDocument(long id, String title) {
        LocalDateTime now = LocalDateTime.now();
        return new KbDocumentView(
                id, "doc-" + id, title, "spring-boot", "UPLOAD", "https://docs.spring.io/",
                "auto-config.md", 2048L, "hash-" + id, 2, "READY", null, "admin",
                now, now, now);
    }
}
