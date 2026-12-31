package com.qingyun.intelligentqa.kb;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 把 Markdown / TXT 文本切成可检索的片段。
 *
 * <p>一期约定：Markdown 标题作为片段的章节名；正文按空行分段后合并，
 * 超过 {@value #MAX_CHUNK_CHARS} 字符的段落再按句子边界切开，相邻片段保留
 * {@value #OVERLAP_CHARS} 字符重叠。代码块中的 # 不会当作标题。</p>
 */
@Component
public class DocumentChunker {

    public static final int MAX_CHUNK_CHARS = 800;
    public static final int OVERLAP_CHARS = 100;
    private static final int BOUNDARY_SEARCH_CHARS = 200;

    public record Chunk(String sectionTitle, String content) {
    }

    public List<Chunk> split(String markdown) {
        if (markdown == null) {
            return List.of();
        }
        String text = normalize(markdown);
        List<Chunk> chunks = new ArrayList<>();
        String sectionTitle = null;
        StringBuilder sectionBody = new StringBuilder();
        boolean inCodeFence = false;

        for (String line : text.split("\n", -1)) {
            String leadingTrimmed = line.stripLeading();
            if (leadingTrimmed.startsWith("```") || leadingTrimmed.startsWith("~~~")) {
                inCodeFence = !inCodeFence;
                sectionBody.append(line).append('\n');
                continue;
            }
            int headingLevel = headingLevel(leadingTrimmed);
            if (!inCodeFence && headingLevel > 0) {
                flush(chunks, sectionTitle, sectionBody);
                sectionTitle = leadingTrimmed.substring(headingLevel).strip();
                if (sectionTitle.isEmpty()) {
                    sectionTitle = null;
                }
                continue;
            }
            sectionBody.append(line).append('\n');
        }
        flush(chunks, sectionTitle, sectionBody);
        return chunks;
    }

    private void flush(List<Chunk> chunks, String sectionTitle, StringBuilder body) {
        String text = body.toString().strip();
        body.setLength(0);
        if (text.isEmpty()) {
            return;
        }
        for (String content : splitBody(text)) {
            chunks.add(new Chunk(sectionTitle, content));
        }
    }

    private List<String> splitBody(String text) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String rawParagraph : text.split("\\n\\s*\\n")) {
            String paragraph = rawParagraph.strip();
            if (paragraph.isEmpty()) {
                continue;
            }
            if (paragraph.length() > MAX_CHUNK_CHARS) {
                flushCurrent(result, current);
                result.addAll(sliceLongParagraph(paragraph));
                continue;
            }
            if (current.length() > 0 && current.length() + 2 + paragraph.length() > MAX_CHUNK_CHARS) {
                flushCurrent(result, current);
            }
            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(paragraph);
        }
        flushCurrent(result, current);
        return result;
    }

    private void flushCurrent(List<String> result, StringBuilder current) {
        if (current.length() > 0) {
            result.add(current.toString());
            current.setLength(0);
        }
    }

    private List<String> sliceLongParagraph(String paragraph) {
        List<String> result = new ArrayList<>();
        int start = 0;
        while (start < paragraph.length()) {
            int end = Math.min(paragraph.length(), start + MAX_CHUNK_CHARS);
            if (end < paragraph.length()) {
                int boundary = findBoundary(paragraph, start, end);
                if (boundary > start + MAX_CHUNK_CHARS / 2) {
                    end = boundary;
                }
            }
            String piece = paragraph.substring(start, end).strip();
            if (!piece.isEmpty()) {
                result.add(piece);
            }
            if (end >= paragraph.length()) {
                break;
            }
            int nextStart = Math.max(end - OVERLAP_CHARS, start + 1);
            while (nextStart < end && Character.isWhitespace(paragraph.charAt(nextStart))) {
                nextStart++;
            }
            start = nextStart;
        }
        return result;
    }

    private int findBoundary(String text, int start, int end) {
        int from = Math.max(start + MAX_CHUNK_CHARS / 2, end - BOUNDARY_SEARCH_CHARS);
        for (int index = end - 1; index >= from; index--) {
            char current = text.charAt(index);
            if (current == '\n' || current == '。' || current == '！' || current == '？'
                    || current == '.' || current == '!' || current == '?') {
                return index + 1;
            }
        }
        return end;
    }

    private int headingLevel(String line) {
        int hashes = 0;
        while (hashes < line.length() && line.charAt(hashes) == '#') {
            hashes++;
        }
        if (hashes == 0 || hashes > 6) {
            return 0;
        }
        if (hashes < line.length() && !Character.isWhitespace(line.charAt(hashes))) {
            return 0;
        }
        return hashes;
    }

    private String normalize(String text) {
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.startsWith("\uFEFF")) {
            normalized = normalized.substring(1);
        }
        if (normalized.startsWith("---\n")) {
            int frontMatterEnd = normalized.indexOf("\n---\n", 4);
            if (frontMatterEnd >= 0) {
                normalized = normalized.substring(frontMatterEnd + 5);
            }
        }
        normalized = normalized.replaceAll("(?s)<!--.*?-->", "");
        normalized = normalized.replaceAll("\\n{3,}", "\n\n");
        return normalized;
    }
}
