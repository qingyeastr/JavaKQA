package com.qingyun.intelligentqa.retrieval;

import com.qingyun.intelligentqa.service.AssistantRuntimeConfigService;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 检索编排。本轮只实现关键词召回这一个分支。
 */
@Service
public class RetrievalService {

    private final RetrievalRepository retrievalRepository;
    private final AssistantRuntimeConfigService runtimeConfigService;

    public RetrievalService(
            RetrievalRepository retrievalRepository,
            AssistantRuntimeConfigService runtimeConfigService) {
        this.retrievalRepository = retrievalRepository;
        this.runtimeConfigService = runtimeConfigService;
    }

    /**
     * 按关键词召回候选片段。
     *
     * @param question 用户问题；空白输入直接返回空列表
     * @return 按 score 降序的候选；同分按 chunkId 升序；没有命中时为空列表
     */
    public List<RetrievalCandidate> searchByKeyword(String question) {
        if (!StringUtils.hasText(question)) {
            return List.of();
        }
        int topK = runtimeConfigService.getSnapshot().retrieval().keywordTopK();
        if (topK <= 0) {
            return List.of();
        }
        return retrievalRepository.findKeywordCandidates(question.trim(), topK);
    }
}
