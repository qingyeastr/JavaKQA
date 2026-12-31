package com.qingyun.intelligentqa.retrieval;

/**
 * 关键词召回返回的候选片段。
 *
 * <p>{@code score} 的范围是 [0,1]，只用于本次排序，不代表“可回答概率”，本轮不参与
 * retrieval.gate.* 的模式判定。</p>
 */
public record RetrievalCandidate(
        long chunkId,
        long documentId,
        String documentTitle,
        String sectionTitle,
        String content,
        String sourceUrl,
        double score) {
}
