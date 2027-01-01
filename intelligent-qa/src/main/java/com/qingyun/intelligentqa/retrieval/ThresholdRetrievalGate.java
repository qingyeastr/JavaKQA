package com.qingyun.intelligentqa.retrieval;

import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 关键词阶段的阈值门。
 *
 * <p>gateScore 取关键词召回 top1 的分数；这是尚未在真实样本上标定的初始口径。</p>
 */
@Component
public class ThresholdRetrievalGate {

    public GateDecision decide(
            List<RetrievalCandidate> candidates,
            RuntimeConfigSnapshot.RetrievalConfig config) {
        double high = config.gateHighThreshold();
        double low = config.gateLowThreshold();
        if (candidates == null || candidates.isEmpty()) {
            return new GateDecision("general", null, high, low, "threshold", "NO_CANDIDATE");
        }

        double score = candidates.get(0).score();
        String mode;
        String reason;
        if (score >= high) {
            mode = "grounded";
            reason = "ABOVE_HIGH";
        } else if (score >= low) {
            mode = "hybrid";
            reason = "GRAY_ZONE";
        } else {
            mode = "general";
            reason = "BELOW_LOW";
        }

        // 召回条数不足时不把 grounded 当成充分证据；低于 low 的 general 不在此改写。
        if ("grounded".equals(mode) && candidates.size() < config.minRecallCount()) {
            mode = "hybrid";
            reason = "LOW_RECALL_COUNT";
        }
        return new GateDecision(mode, score, high, low, "threshold", reason);
    }
}
