package com.qingyun.intelligentqa.llm;

import java.util.List;

public record ParsedAnswer(
        String content,
        List<Integer> usedIndexes) {
}
