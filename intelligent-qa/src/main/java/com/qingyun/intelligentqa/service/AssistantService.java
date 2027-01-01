package com.qingyun.intelligentqa.service;

import com.qingyun.intelligentqa.api.assistant.AssistantChatRequest;
import com.qingyun.intelligentqa.api.assistant.AssistantChatResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantCitationResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantConversationCreatedResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantConversationMessagesResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantConversationSummaryResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantHealthResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantMessageResponse;
import com.qingyun.intelligentqa.api.assistant.AssistantRuntimeConfigResponse;
import com.qingyun.intelligentqa.domain.AssistantCitation;
import com.qingyun.intelligentqa.domain.AssistantConversation;
import com.qingyun.intelligentqa.domain.AssistantMessage;
import com.qingyun.intelligentqa.llm.AnswerParser;
import com.qingyun.intelligentqa.llm.ChatModelClient;
import com.qingyun.intelligentqa.llm.ChatModelException;
import com.qingyun.intelligentqa.llm.ChatModelResult;
import com.qingyun.intelligentqa.llm.ParsedAnswer;
import com.qingyun.intelligentqa.llm.PromptAssembler;
import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import com.qingyun.intelligentqa.repository.CitationRepository;
import com.qingyun.intelligentqa.repository.ConversationRepository;
import com.qingyun.intelligentqa.repository.GateLogRepository;
import com.qingyun.intelligentqa.repository.MessageRepository;
import com.qingyun.intelligentqa.retrieval.GateDecision;
import com.qingyun.intelligentqa.retrieval.RetrievalCandidate;
import com.qingyun.intelligentqa.retrieval.RetrievalService;
import com.qingyun.intelligentqa.retrieval.ThresholdRetrievalGate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private static final String DEFAULT_USER = "anonymous";
    private static final String DEFAULT_TITLE = "新对话";
    private static final String ACTIVE_STATUS = "ACTIVE";
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_REFUSED = "REFUSED";
    private static final String STATUS_FAILED = "FAILED";

    private final AssistantRuntimeConfigService runtimeConfigService;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final CitationRepository citationRepository;
    private final RetrievalService retrievalService;
    private final ThresholdRetrievalGate retrievalGate;
    private final PromptAssembler promptAssembler;
    private final AnswerParser answerParser;
    private final ChatModelClient chatModelClient;
    private final GateLogRepository gateLogRepository;
    private final TransactionTemplate transactionTemplate;

    public AssistantService(
            AssistantRuntimeConfigService runtimeConfigService,
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            CitationRepository citationRepository,
            RetrievalService retrievalService,
            ThresholdRetrievalGate retrievalGate,
            PromptAssembler promptAssembler,
            AnswerParser answerParser,
            ChatModelClient chatModelClient,
            GateLogRepository gateLogRepository,
            PlatformTransactionManager transactionManager) {
        this.runtimeConfigService = runtimeConfigService;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.citationRepository = citationRepository;
        this.retrievalService = retrievalService;
        this.retrievalGate = retrievalGate;
        this.promptAssembler = promptAssembler;
        this.answerParser = answerParser;
        this.chatModelClient = chatModelClient;
        this.gateLogRepository = gateLogRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public AssistantConversationCreatedResponse createConversation(String userId) {
        AssistantConversation conversation = createConversationRecord(normalizeUserId(userId));
        return new AssistantConversationCreatedResponse(
                conversation.conversationId(),
                conversation.title(),
                conversation.createdAt());
    }

    public List<AssistantConversationSummaryResponse> listConversations(String userId) {
        String normalizedUserId = normalizeUserId(userId);
        return conversationRepository.findByUserId(normalizedUserId).stream()
                .map(this::toSummaryResponse)
                .toList();
    }

    public AssistantConversationMessagesResponse conversationMessages(String userId, String conversationId) {
        AssistantConversation conversation = requireConversation(normalizeUserId(userId), conversationId);
        List<AssistantMessageResponse> messages = messageRepository.findByConversationId(conversationId).stream()
                .map(this::toMessageResponse)
                .toList();
        return new AssistantConversationMessagesResponse(
                conversation.conversationId(),
                conversation.title(),
                conversation.status(),
                messages);
    }

    @Transactional
    public void deleteConversation(String userId, String conversationId) {
        AssistantConversation conversation = requireConversation(normalizeUserId(userId), conversationId);
        LocalDateTime deletedAt = LocalDateTime.now();
        messageRepository.softDeleteByConversationId(conversation.conversationId(), deletedAt);
        conversationRepository.softDelete(conversation.conversationId(), conversation.userId(), deletedAt);
    }

    public AssistantChatResponse chat(String userId, AssistantChatRequest request) {
        long totalStart = System.nanoTime();
        String normalizedUserId = normalizeUserId(userId);
        AssistantConversation conversation = StringUtils.hasText(request.conversationId())
                ? requireConversation(normalizedUserId, request.conversationId())
                : createConversationRecord(normalizedUserId);

        RuntimeConfigSnapshot snapshot = runtimeConfigService.getSnapshot();
        RuntimeConfigSnapshot.RetrievalConfig retrievalConfig = snapshot.retrieval();
        String trimmedQuestion = request.message().trim();

        long retrievalStart = System.nanoTime();
        List<RetrievalCandidate> candidates = List.of();
        String fallbackReason = null;
        try {
            candidates = retrievalService.searchByKeyword(trimmedQuestion);
        } catch (RuntimeException exception) {
            // 检索异常时按设计降级 general；完整异常只记类型，不记录用户问题。
            log.warn("关键词召回失败，降级 general: {}", exception.getClass().getSimpleName());
            fallbackReason = "RETRIEVAL_UNAVAILABLE";
        }
        long retrievalMs = elapsedMs(retrievalStart);

        long gateStart = System.nanoTime();
        GateDecision gate = fallbackReason == null
                ? retrievalGate.decide(candidates, retrievalConfig)
                : new GateDecision("general", null, retrievalConfig.gateHighThreshold(),
                        retrievalConfig.gateLowThreshold(), "fallback", fallbackReason);
        long gateMs = elapsedMs(gateStart);

        String answerMode = gate.mode();
        String gateReason = gate.reason();
        String decidedBy = gate.decidedBy();
        String answer = "";
        String status = STATUS_SUCCESS;
        List<AssistantCitation> citations = List.of();
        Integer inputTokens = null;
        Integer outputTokens = null;
        String modelId = snapshot.model().modelId();
        AssistantChatResponse.ErrorDetail error = null;

        long generationStart = System.nanoTime();
        try {
            String systemPrompt = promptAssembler.buildSystemPrompt(snapshot.prompt(), answerMode, candidates);
            ChatModelResult modelResult = chatModelClient.complete(systemPrompt, trimmedQuestion);
            if (StringUtils.hasText(modelResult.modelId())) {
                modelId = modelResult.modelId();
            }
            inputTokens = modelResult.inputTokens();
            outputTokens = modelResult.outputTokens();
            String rawAnswer = modelResult.content();

            if ("general".equals(answerMode) && answerParser.isRefused(rawAnswer)) {
                answerMode = "refused";
                status = STATUS_REFUSED;
                gateReason = "DOMAIN_REFUSED";
                decidedBy = "model";
                answer = snapshot.prompt().refusedTemplate();
            } else {
                int validChunkCount = "general".equals(answerMode) ? 0 : candidates.size();
                ParsedAnswer parsed = answerParser.parse(rawAnswer, validChunkCount);
                answer = parsed.content();
                citations = buildCitations(candidates, parsed.usedIndexes());
                if ("grounded".equals(answerMode) && parsed.usedIndexes().isEmpty()) {
                    answerMode = "hybrid";
                    gateReason = "CITATION_MISSING";
                    citations = List.of();
                }
            }
        } catch (ChatModelException exception) {
            status = STATUS_FAILED;
            answer = "";
            error = new AssistantChatResponse.ErrorDetail(exception.code(), exception.getMessage());
            inputTokens = null;
            outputTokens = null;
        }
        long generationMs = elapsedMs(generationStart);
        long totalMs = elapsedMs(totalStart);

        LocalDateTime now = LocalDateTime.now();
        String userMessageId = UUID.randomUUID().toString();
        String assistantMessageId = UUID.randomUUID().toString();
        String storedAssistantContent = STATUS_FAILED.equals(status) && error != null ? error.message() : answer;
        AssistantMessage userMessage = new AssistantMessage(
                userMessageId,
                conversation.conversationId(),
                "user",
                trimmedQuestion,
                STATUS_SUCCESS,
                answerMode,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                List.of(),
                now);
        AssistantMessage assistantMessage = new AssistantMessage(
                assistantMessageId,
                conversation.conversationId(),
                "assistant",
                storedAssistantContent,
                status,
                answerMode,
                gate.score(),
                gateReason,
                decidedBy,
                inputTokens,
                outputTokens,
                modelId,
                (int) Math.min(Integer.MAX_VALUE, totalMs),
                List.of(),
                citations,
                now);
        String gateLogMode = "refused".equals(answerMode) ? "refused" : gate.mode();
        String gateLogDecidedBy = "refused".equals(answerMode) ? "model" : gate.decidedBy();
        AssistantConversation refreshedConversation = refreshConversation(conversation, trimmedQuestion, now);
        List<AssistantCitation> persistedCitations = citations;
        List<RetrievalCandidate> persistedCandidates = candidates;
        transactionTemplate.executeWithoutResult(transactionStatus -> {
            messageRepository.insert(userMessage);
            messageRepository.insert(assistantMessage);
            citationRepository.insertAll(assistantMessageId, persistedCitations);
            gateLogRepository.insert(
                    conversation.conversationId(),
                    assistantMessageId,
                    sha256(trimmedQuestion),
                    persistedCandidates.size(),
                    persistedCandidates.stream().map(RetrievalCandidate::score).toList(),
                    gate.score(),
                    gate.high(),
                    gate.low(),
                    gateLogMode,
                    gateLogDecidedBy);
            conversationRepository.update(refreshedConversation);
        });

        AssistantChatResponse.Usage usage = STATUS_FAILED.equals(status)
                ? null
                : new AssistantChatResponse.Usage(
                        inputTokens == null ? 0 : inputTokens,
                        outputTokens == null ? 0 : outputTokens);
        return new AssistantChatResponse(
                refreshedConversation.conversationId(),
                userMessageId,
                assistantMessageId,
                answerMode,
                status,
                answer,
                citations.stream().map(this::toCitationResponse).toList(),
                List.of(),
                new AssistantChatResponse.Gate(gate.score(), gate.high(), gate.low(), decidedBy, gateReason),
                usage,
                modelId,
                new AssistantChatResponse.Latency(retrievalMs, gateMs, generationMs, totalMs),
                assistantMessage.createdAt(),
                error);
    }

    public AssistantRuntimeConfigResponse runtimeConfig() {
        return runtimeConfigService.getRuntimeConfig();
    }

    public AssistantHealthResponse health() {
        return new AssistantHealthResponse("UP", LocalDateTime.now(), conversationRepository.countActive());
    }

    private AssistantConversation createConversationRecord(String userId) {
        LocalDateTime now = LocalDateTime.now();
        AssistantConversation conversation = new AssistantConversation(
                UUID.randomUUID().toString(),
                userId,
                DEFAULT_TITLE,
                ACTIVE_STATUS,
                null,
                now,
                now);
        conversationRepository.insert(conversation);
        return conversation;
    }

    private AssistantConversation requireConversation(String userId, String conversationId) {
        return conversationRepository.findOwned(conversationId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "会话不存在"));
    }

    private AssistantConversation refreshConversation(
            AssistantConversation conversation,
            String latestQuestion,
            LocalDateTime updatedAt) {
        String title = conversation.title();
        if (!StringUtils.hasText(title) || DEFAULT_TITLE.equals(title)) {
            title = buildConversationTitle(latestQuestion);
        }
        return new AssistantConversation(
                conversation.conversationId(),
                conversation.userId(),
                title,
                ACTIVE_STATUS,
                updatedAt,
                conversation.createdAt(),
                updatedAt);
    }

    private AssistantConversationSummaryResponse toSummaryResponse(AssistantConversation conversation) {
        String lastContent = messageRepository.findLastContent(conversation.conversationId());
        String preview = !StringUtils.hasText(lastContent)
                ? "等待你的第一条问题"
                : abbreviate(lastContent, 38);
        return new AssistantConversationSummaryResponse(
                conversation.conversationId(),
                conversation.title(),
                preview,
                conversation.status(),
                conversation.lastMessageAt(),
                conversation.updatedAt());
    }

    private AssistantMessageResponse toMessageResponse(AssistantMessage message) {
        return new AssistantMessageResponse(
                message.messageId(),
                message.role(),
                message.content(),
                message.status(),
                "assistant".equals(message.role()) ? message.answerMode() : null,
                message.modelId(),
                message.latencyMs(),
                message.followUpSuggestions(),
                citationRepository.findByMessageId(message.messageId()).stream()
                        .map(this::toCitationResponse)
                        .toList(),
                message.createdAt());
    }

    private AssistantCitationResponse toCitationResponse(AssistantCitation citation) {
        return new AssistantCitationResponse(
                citation.index(),
                citation.documentId(),
                citation.chunkId(),
                citation.documentTitle(),
                citation.sectionTitle(),
                citation.snippet(),
                citation.sourceUrl(),
                citation.score());
    }

    private List<AssistantCitation> buildCitations(
            List<RetrievalCandidate> candidates,
            List<Integer> usedIndexes) {
        return usedIndexes.stream()
                .sorted()
                .map(index -> {
                    RetrievalCandidate candidate = candidates.get(index - 1);
                    return new AssistantCitation(
                            index,
                            candidate.documentId(),
                            candidate.chunkId(),
                            candidate.documentTitle(),
                            candidate.sectionTitle(),
                            candidate.content(),
                            candidate.sourceUrl(),
                            candidate.score());
                })
                .toList();
    }

    private String normalizeUserId(String userId) {
        return StringUtils.hasText(userId) ? userId.trim() : DEFAULT_USER;
    }

    private String buildConversationTitle(String question) {
        return abbreviate(question.replaceAll("\\s+", " "), 18);
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM 不支持 SHA-256", exception);
        }
    }

    private String abbreviate(String text, int maxLength) {
        if (!StringUtils.hasText(text)) {
            return DEFAULT_TITLE;
        }
        String normalized = text.trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, Math.max(0, maxLength - 1)) + "…";
    }
}
