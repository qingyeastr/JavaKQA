package com.qingyun.intelligentqa.service;

import com.qingyun.intelligentqa.api.assistant.AssistantRuntimeConfigResponse;
import com.qingyun.intelligentqa.remote.RuntimeConfigClient;
import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 运行时配置的唯一读取入口。
 *
 * <p>配置优先级：system-config 内部接口（remote）→ 上次成功快照（cached）→
 * 本地 properties（local）。启动时拉取一次，之后按固定间隔刷新。</p>
 */
@Service
public class AssistantRuntimeConfigService {

    public static final String SOURCE_REMOTE = "remote";
    public static final String SOURCE_CACHED = "cached";
    public static final String SOURCE_LOCAL = "local";

    private static final String DEFAULT_SYSTEM_TEMPLATE = """
            你是 JavaKQA 的问答助手，服务对象是需要排查问题和学习原理的 Java 后端开发者。
            专业范围：Java 语言与 JDK/JVM、Spring 与 Spring Boot、MyBatis、RocketMQ、Redis、MySQL、
            以及并发、分布式、消息中间件等后端工程主题。

            通用要求：
            1. 用中文回答；先给结论，再按要点展开；代码放在 ``` 围栏里。
            2. 不要输出与问题无关的寒暄、不要复述问题本身。
            3. 不确定的地方必须明确说"不确定"，禁止用自信语气掩盖不确定性。
            4. 严禁编造文档名称、章节名、URL、API 参数默认值。""";

    private static final String DEFAULT_GROUNDED_TEMPLATE = """
            【本轮模式：grounded——只能使用给定文档片段作答】

            以下是知识库检索到的官方文档片段，编号为 [1] ~ [{chunkCount}]：

            {chunks}

            回答规则：
            1. 答案必须完全建立在上述片段之上，不得引入片段之外的技术事实。
            2. 每个结论后面标注支撑它的编号，例如 [1] 或 [1][3]。
            3. **只能使用上面出现的编号**，不得编造新编号；片段未提及的内容不得写。
            4. 若片段之间相互冲突，分别陈述并注明各自编号。
            5. 若片段不足以完整回答，只回答片段能支撑的部分，末尾另起一行写：
               「未覆盖部分：……」——不要自行补全。""";

    private static final String DEFAULT_HYBRID_TEMPLATE = """
            【本轮模式：hybrid——片段为主，允许基于自身知识补充】

            以下是知识库检索到的部分相关片段，编号 [1] ~ [{chunkCount}]。它们可能只覆盖了问题的一部分：

            {chunks}

            回答规则：
            1. 先回答能被片段支撑的部分，每个结论标注 [n]。
            2. 片段未覆盖的部分，可以基于自身知识补充，但**必须单独放在最后一节**，
               节标题固定为「补充说明（未经文档验证）」。
            3. 在该节内部**不得出现任何 [n] 标记**——自身知识不能伪装成有出处。
            4. 若补充内容你也拿不准，直接写"不确定"，并给出核实方向（例如"建议查阅 X 官方文档的 Y 章节"，
               但不得写出具体 URL）。""";

    private static final String DEFAULT_GENERAL_TEMPLATE = """
            【本轮模式：general——知识库未检索到相关文档】

            规则：
            1. 本轮**没有任何可引用来源**，不要编造出处、链接或章节名。
            2. 可以基于自身知识回答，但要意识到内容可能过时或不准确。
            3. 回答末尾必须原样附加一行：
               ⚠️ 以上内容未引用知识库文档，仅供参考。
            4. 领域校验：若问题不属于 Java 后端技术范围，**不要回答内容**，
               只输出一行：REFUSED||<一句委婉说明并引导用户提后端问题>""";

    private static final String DEFAULT_REFUSED_TEMPLATE =
            "这个问题不在 Java 后端技术范围内。你可以换一个 Spring、MyBatis、RocketMQ、Redis、MySQL 或 JVM 相关的问题。";

    private final RuntimeConfigClient runtimeConfigClient;
    private final RuntimeConfigSnapshot localSnapshot;
    private final AtomicReference<EffectiveConfig> activeConfig;

    public AssistantRuntimeConfigService(
            RuntimeConfigClient runtimeConfigClient,
            @Value("${app.assistant.runtime.model-id:deepseek-flash}") String modelId,
            @Value("${app.assistant.runtime.api-base-url:https://api.deepseek.com}") String apiBaseUrl,
            @Value("${app.assistant.runtime.api-key:}") String apiKey,
            @Value("${app.assistant.runtime.thinking-enabled:false}") boolean thinkingEnabled,
            @Value("${app.assistant.runtime.max-output-tokens:1024}") int maxOutputTokens,
            @Value("${app.assistant.runtime.temperature:0.3}") double temperature,
            @Value("${app.assistant.runtime.embedding-model-name:bge-m3}") String embeddingModelName,
            @Value("${app.assistant.runtime.embedding-dimension:1024}") int embeddingDimension,
            @Value("${app.assistant.runtime.embedding-api-url:http://localhost:11434/v1/embeddings}")
            String embeddingApiUrl,
            @Value("${app.assistant.runtime.keyword-top-k:10}") int keywordTopK,
            @Value("${app.assistant.runtime.semantic-top-k:8}") int semanticTopK,
            @Value("${app.assistant.runtime.hybrid-weight:0.60}") double hybridWeight,
            @Value("${app.assistant.runtime.similarity-threshold:0.75}") double similarityThreshold,
            @Value("${app.assistant.runtime.min-recall-count:3}") int minRecallCount,
            @Value("${app.assistant.runtime.gate-high-threshold:0.78}") double gateHighThreshold,
            @Value("${app.assistant.runtime.gate-low-threshold:0.45}") double gateLowThreshold,
            @Value("${app.assistant.runtime.system-template:}") String systemTemplate,
            @Value("${app.assistant.runtime.grounded-template:}") String groundedTemplate,
            @Value("${app.assistant.runtime.hybrid-template:}") String hybridTemplate,
            @Value("${app.assistant.runtime.general-template:}") String generalTemplate,
            @Value("${app.assistant.runtime.refused-template:}") String refusedTemplate,
            @Value("${app.assistant.runtime.context-window-size:6}") int contextWindowSize,
            @Value("${app.assistant.runtime.answer-max-length:1200}") int answerMaxLength,
            @Value("${app.assistant.runtime.knowledge-upload-enabled:true}") boolean knowledgeUploadEnabled,
            @Value("${app.assistant.runtime.feedback-enabled:true}") boolean feedbackEnabled,
            @Value("${app.assistant.runtime.analytics-enabled:true}") boolean analyticsEnabled) {
        this.runtimeConfigClient = runtimeConfigClient;
        this.localSnapshot = new RuntimeConfigSnapshot(
                new RuntimeConfigSnapshot.ModelConfig(
                        modelId,
                        apiBaseUrl,
                        apiKey,
                        thinkingEnabled,
                        maxOutputTokens,
                        temperature,
                        embeddingModelName,
                        embeddingDimension,
                        embeddingApiUrl),
                new RuntimeConfigSnapshot.RetrievalConfig(
                        keywordTopK,
                        semanticTopK,
                        hybridWeight,
                        similarityThreshold,
                        minRecallCount,
                        gateHighThreshold,
                        gateLowThreshold),
                new RuntimeConfigSnapshot.PromptConfig(
                        fallback(systemTemplate, DEFAULT_SYSTEM_TEMPLATE),
                        fallback(groundedTemplate, DEFAULT_GROUNDED_TEMPLATE),
                        fallback(hybridTemplate, DEFAULT_HYBRID_TEMPLATE),
                        fallback(generalTemplate, DEFAULT_GENERAL_TEMPLATE),
                        fallback(refusedTemplate, DEFAULT_REFUSED_TEMPLATE),
                        contextWindowSize,
                        answerMaxLength),
                new RuntimeConfigSnapshot.SystemSwitchConfig(
                        knowledgeUploadEnabled,
                        feedbackEnabled,
                        analyticsEnabled));
        this.activeConfig = new AtomicReference<>(new EffectiveConfig(localSnapshot, SOURCE_LOCAL));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadOnStartup() {
        refresh();
    }

    @Scheduled(fixedDelayString = "${app.runtime-config.refresh-interval-ms:60000}")
    public void refresh() {
        Optional<RuntimeConfigSnapshot> fetched = runtimeConfigClient.fetch();
        if (fetched.isPresent()) {
            activeConfig.set(new EffectiveConfig(fetched.get(), SOURCE_REMOTE));
            return;
        }
        EffectiveConfig previous = activeConfig.get();
        if (SOURCE_REMOTE.equals(previous.source())) {
            // 保留上一次成功快照，并把来源降级为 cached，便于排查后台配置是否真的拉到。
            activeConfig.set(new EffectiveConfig(previous.snapshot(), SOURCE_CACHED));
        }
    }

    public AssistantRuntimeConfigResponse getRuntimeConfig() {
        EffectiveConfig effective = activeConfig.get();
        RuntimeConfigSnapshot snapshot = effective.snapshot();
        return new AssistantRuntimeConfigResponse(
                effective.source(),
                new AssistantRuntimeConfigResponse.ModelConfig(
                        snapshot.model().modelId(),
                        snapshot.model().apiBaseUrl(),
                        apiKeyConfigured(snapshot.model().apiKey()),
                        snapshot.model().thinkingEnabled(),
                        snapshot.model().maxOutputTokens(),
                        snapshot.model().temperature(),
                        snapshot.model().embeddingModelName(),
                        snapshot.model().embeddingDimension(),
                        snapshot.model().embeddingApiUrl()),
                new AssistantRuntimeConfigResponse.RetrievalConfig(
                        snapshot.retrieval().keywordTopK(),
                        snapshot.retrieval().semanticTopK(),
                        snapshot.retrieval().hybridWeight(),
                        snapshot.retrieval().similarityThreshold(),
                        snapshot.retrieval().minRecallCount(),
                        snapshot.retrieval().gateHighThreshold(),
                        snapshot.retrieval().gateLowThreshold()),
                new AssistantRuntimeConfigResponse.PromptConfig(
                        snapshot.prompt().systemTemplate(),
                        snapshot.prompt().groundedTemplate(),
                        snapshot.prompt().hybridTemplate(),
                        snapshot.prompt().generalTemplate(),
                        snapshot.prompt().refusedTemplate(),
                        snapshot.prompt().contextWindowSize(),
                        snapshot.prompt().answerMaxLength()),
                new AssistantRuntimeConfigResponse.SystemSwitchConfig(
                        snapshot.system().knowledgeUploadEnabled(),
                        snapshot.system().feedbackEnabled(),
                        snapshot.system().analyticsEnabled()));
    }

    /**
     * 给编排链路使用的内部快照（含 API Key），不得直接序列化到响应。
     */
    public RuntimeConfigSnapshot getSnapshot() {
        return activeConfig.get().snapshot();
    }

    public String getSource() {
        return activeConfig.get().source();
    }

    private static String fallback(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value : defaultValue;
    }

    private static boolean apiKeyConfigured(String apiKey) {
        return StringUtils.hasText(apiKey) && !"sk-replace-with-real-key".equals(apiKey.trim());
    }

    private record EffectiveConfig(RuntimeConfigSnapshot snapshot, String source) {
    }
}
