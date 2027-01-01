package com.qingyun.intelligentqa.llm;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 后端引用解析：只保留正文实际使用的 [n]，越界 / 非法编号从正文中剥离。
 */
@Component
public class AnswerParser {

    private static final Pattern CITATION_PATTERN = Pattern.compile("\\[(\\d+)]");
    private static final Logger log = LoggerFactory.getLogger(AnswerParser.class);

    public boolean isRefused(String content) {
        return content != null && content.stripLeading().startsWith("REFUSED||");
    }

    public ParsedAnswer parse(String answer, int validChunkCount) {
        if (answer == null) {
            return new ParsedAnswer("", List.of());
        }
        Matcher matcher = CITATION_PATTERN.matcher(answer);
        StringBuilder content = new StringBuilder();
        List<Integer> usedIndexes = new ArrayList<>();
        while (matcher.find()) {
            Integer index = parseIndex(matcher.group(1));
            if (index != null && index >= 1 && index <= validChunkCount) {
                if (!usedIndexes.contains(index)) {
                    usedIndexes.add(index);
                }
                matcher.appendReplacement(content, Matcher.quoteReplacement(matcher.group()));
            } else {
                log.warn("剥离越界或非法引用编号: [{}]", matcher.group(1));
                matcher.appendReplacement(content, "");
            }
        }
        matcher.appendTail(content);
        usedIndexes.sort(Integer::compareTo);
        return new ParsedAnswer(content.toString(), List.copyOf(usedIndexes));
    }

    private Integer parseIndex(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
