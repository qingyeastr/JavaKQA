package com.qingyun.intelligentqa.retrieval;

/**
 * 阈值门的判定结果。
 *
 * <p>{@code score} 只在这个关键词阶段使用；语义 / 混合接入后要重新标定阈值。</p>
 */
public record GateDecision(
        String mode,
        Double score,
        double high,
        double low,
        String decidedBy,
        String reason) {
}
