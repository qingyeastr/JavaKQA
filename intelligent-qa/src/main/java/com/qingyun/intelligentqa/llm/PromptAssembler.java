package com.qingyun.intelligentqa.llm;

import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import com.qingyun.intelligentqa.retrieval.RetrievalCandidate;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按回答模式选择 Prompt 模板，并把候选片段编号后注入 system prompt。
 */
@Component
public class PromptAssembler {

    public String buildSystemPrompt(
            RuntimeConfigSnapshot.PromptConfig prompt,
            String answerMode,
            List<RetrievalCandidate> candidates) {
        String template = switch (answerMode) {
            case "grounded" -> prompt.groundedTemplate();
            case "hybrid" -> prompt.hybridTemplate();
            case "general" -> prompt.generalTemplate();
            default -> throw new IllegalArgumentException("不支持的回答模式: " + answerMode);
        };
        List<RetrievalCandidate> effectiveCandidates = "general".equals(answerMode) ? List.of() : candidates;
        String chunks = formatChunks(effectiveCandidates);
        String modePrompt = template
                .replace("{chunkCount}", Integer.toString(effectiveCandidates.size()))
                .replace("{chunks}", chunks);
        return prompt.systemTemplate() + "\n\n" + modePrompt;
    }

    private String formatChunks(List<RetrievalCandidate> candidates) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < candidates.size(); i++) {
            RetrievalCandidate candidate = candidates.get(i);
            if (i > 0) {
                builder.append("\n\n");
            }
            builder.append('[').append(i + 1).append("] ");
            if (StringUtils.hasText(candidate.documentTitle())) {
                builder.append("文档：").append(candidate.documentTitle());
            }
            if (StringUtils.hasText(candidate.sectionTitle())) {
                builder.append("；章节：").append(candidate.sectionTitle());
            }
            builder.append('\n').append(candidate.content()).append('\n');
        }
        return builder.toString();
    }
}
