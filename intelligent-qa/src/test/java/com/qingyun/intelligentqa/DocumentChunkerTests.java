package com.qingyun.intelligentqa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.qingyun.intelligentqa.kb.DocumentChunker;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentChunkerTests {

    private final DocumentChunker chunker = new DocumentChunker();

    @Test
    void shouldSplitByMarkdownHeadingsAndKeepSectionTitles() {
        String markdown = """
                # Spring Boot 自动配置

                Spring Boot 通过条件注解决定是否注册 Bean。

                ## 条件注解

                常用注解包括 @ConditionalOnClass、@ConditionalOnProperty。
                """;

        List<DocumentChunker.Chunk> chunks = chunker.split(markdown);

        assertEquals(2, chunks.size());
        assertEquals("Spring Boot 自动配置", chunks.get(0).sectionTitle());
        assertTrue(chunks.get(0).content().contains("条件注解"));
        assertEquals("条件注解", chunks.get(1).sectionTitle());
        assertTrue(chunks.get(1).content().contains("@ConditionalOnClass"));
    }

    @Test
    void shouldNotTreatHashInsideCodeFenceAsHeading() {
        String markdown = """
                ## 示例

                ```bash
                # 这是注释，不是标题
                echo hello
                ```

                结束。
                """;

        List<DocumentChunker.Chunk> chunks = chunker.split(markdown);

        assertEquals(1, chunks.size());
        assertEquals("示例", chunks.get(0).sectionTitle());
        assertTrue(chunks.get(0).content().contains("# 这是注释"));
    }

    @Test
    void shouldSplitLongParagraphWithOverlap() {
        String paragraph = "Spring Boot 自动配置会按照条件注解决定是否注册 Bean。".repeat(45);

        List<DocumentChunker.Chunk> chunks = chunker.split(paragraph);

        assertTrue(chunks.size() >= 2);
        for (DocumentChunker.Chunk chunk : chunks) {
            assertTrue(chunk.content().length() <= DocumentChunker.MAX_CHUNK_CHARS + 20);
            assertFalse(chunk.content().isBlank());
        }
        assertTrue(chunks.get(0).content().length() > DocumentChunker.MAX_CHUNK_CHARS / 2);
    }

    @Test
    void shouldReturnEmptyListForBlankText() {
        assertTrue(chunker.split(" \n\n ").isEmpty());
        assertTrue(chunker.split(null).isEmpty());
    }

    @Test
    void shouldDropFrontMatterAndHtmlCommentsBeforeSlicing() {
        String markdown = """
                ---
                title: Spring Boot
                source: test
                ---

                <!-- 这段注释不应进入切片 -->
                ## 小节

                正文内容。
                """;

        List<DocumentChunker.Chunk> chunks = chunker.split(markdown);

        assertEquals(1, chunks.size());
        assertEquals("小节", chunks.get(0).sectionTitle());
        assertTrue(chunks.get(0).content().contains("正文内容"));
        assertFalse(chunks.get(0).content().contains("title: Spring Boot"));
        assertFalse(chunks.get(0).content().contains("这段注释"));
    }
}
