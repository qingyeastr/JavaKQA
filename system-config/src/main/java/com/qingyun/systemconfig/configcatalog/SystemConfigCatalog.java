package com.qingyun.systemconfig.configcatalog;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 后台固定配置目录。逐键以《需求基线与待办清单》第 5 节的配置账本为准：
 * 只保留本轮问答链路、知识库、反馈与分析真正会读取的项。
 */
public final class SystemConfigCatalog {

    private static final String SYSTEM_TEMPLATE = """
            你是 JavaKQA 的问答助手，服务对象是需要排查问题和学习原理的 Java 后端开发者。
            专业范围：Java 语言与 JDK/JVM、Spring 与 Spring Boot、MyBatis、RocketMQ、Redis、MySQL、
            以及并发、分布式、消息中间件等后端工程主题。

            通用要求：
            1. 用中文回答；先给结论，再按要点展开；代码放在 ``` 围栏里。
            2. 不要输出与问题无关的寒暄、不要复述问题本身。
            3. 不确定的地方必须明确说"不确定"，禁止用自信语气掩盖不确定性。
            4. 严禁编造文档名称、章节名、URL、API 参数默认值。""";

    private static final String GROUNDED_TEMPLATE = """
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

    private static final String HYBRID_TEMPLATE = """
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

    private static final String GENERAL_TEMPLATE = """
            【本轮模式：general——知识库未检索到相关文档】

            规则：
            1. 本轮**没有任何可引用来源**，不要编造出处、链接或章节名。
            2. 可以基于自身知识回答，但要意识到内容可能过时或不准确。
            3. 回答末尾必须原样附加一行：
               ⚠️ 以上内容未引用知识库文档，仅供参考。
            4. 领域校验：若问题不属于 Java 后端技术范围，**不要回答内容**，
               只输出一行：REFUSED||<一句委婉说明并引导用户提后端问题>""";

    private static final String REFUSED_TEMPLATE =
            "这个问题不在 Java 后端技术范围内。你可以换一个 Spring、MyBatis、RocketMQ、Redis、MySQL 或 JVM 相关的问题。";

    private static final List<ConfigGroupDefinition> GROUPS = List.of(
            new ConfigGroupDefinition("model", "模型配置", "管理当前大语言模型与 Embedding 的接入参数。", 10),
            new ConfigGroupDefinition("retrieval", "检索参数配置", "管理关键词检索、语义检索、混合检索和阈值门参数。", 20),
            new ConfigGroupDefinition("prompt", "问答参数配置", "管理四模式 Prompt、多轮上下文和答案长度。", 30),
            new ConfigGroupDefinition("system", "系统开关配置", "管理知识库上传、用户反馈与数据分析开关。", 40));

    private static final List<ConfigItemDefinition> ITEMS = List.of(
            new ConfigItemDefinition("model.llm.model-id", "当前模型 ID", "model", "string", "deepseek-flash",
                    "当前用于智能问答生成的大语言模型 ID。", true, 10, false),
            new ConfigItemDefinition("model.llm.api-base-url", "请求地址（API Base URL）", "model", "string",
                    "https://api.deepseek.com", "当前模型供应商的请求基址，用于拼接实际接口调用。", true, 20, false),
            new ConfigItemDefinition("model.llm.api-key", "模型 API Key", "model", "string", "sk-replace-with-real-key",
                    "访问当前模型供应商所需的 API Key。", true, 30, true),
            new ConfigItemDefinition("model.llm.thinking-enabled", "启用思考模式", "model", "boolean", "false",
                    "是否让 DeepSeek 开启思考模式；技术问答默认关闭以降低延迟。", true, 40, false),
            new ConfigItemDefinition("model.llm.max-output-tokens", "最大输出 Token 数", "model", "number", "1024",
                    "单次回答的最大输出 token 数，作为成本护栏。", true, 50, false),
            new ConfigItemDefinition("model.llm.temperature", "采样温度", "model", "number", "0.3",
                    "技术问答的采样温度，越低越稳定。", true, 60, false),

            new ConfigItemDefinition("model.embedding.name", "Embedding 模型名称", "model", "string", "bge-m3",
                    "知识片段和用户问题向量化所使用的 Embedding 模型名称。", true, 70, false),
            new ConfigItemDefinition("model.embedding.dimension", "向量维度", "model", "number", "1024",
                    "Embedding 输出向量维度，需与 pgvector 列定义一致。", true, 80, false),
            new ConfigItemDefinition("model.embedding.api-url", "Embedding 接口地址", "model", "string",
                    "http://localhost:11434/v1/embeddings", "Ollama 提供的 OpenAI 兼容 Embedding 接口地址。",
                    true, 90, false),

            new ConfigItemDefinition("retrieval.keyword.top-k", "关键词检索 TopK", "retrieval", "number", "10",
                    "关键词检索阶段返回的候选片段数量。", true, 10, false),
            new ConfigItemDefinition("retrieval.semantic.top-k", "语义检索 TopK", "retrieval", "number", "8",
                    "语义检索阶段返回的候选片段数量。", true, 20, false),
            new ConfigItemDefinition("retrieval.hybrid.weight", "混合检索权重", "retrieval", "number", "0.60",
                    "关键词检索与语义检索结果融合时的权重。", true, 30, false),
            new ConfigItemDefinition("retrieval.similarity-threshold", "语义相似度阈值", "retrieval", "number", "0.75",
                    "语义检索召回的相似度下限。", true, 40, false),
            new ConfigItemDefinition("retrieval.min-recall-count", "最低召回条数", "retrieval", "number", "3",
                    "问答前至少需要保留的召回片段数量。", true, 50, false),
            new ConfigItemDefinition("retrieval.gate.high-threshold", "检索门高阈值", "retrieval", "number", "0.78",
                    "检索门分数不低于该值时判定为 grounded。", true, 60, false),
            new ConfigItemDefinition("retrieval.gate.low-threshold", "检索门低阈值", "retrieval", "number", "0.45",
                    "检索门分数低于该值时判定为 general，灰区固定走 hybrid。", true, 70, false),

            new ConfigItemDefinition("prompt.system.template", "系统提示词基座", "prompt", "string", SYSTEM_TEMPLATE,
                    "所有回答模式共用的系统提示词基座。", true, 10, false),
            new ConfigItemDefinition("prompt.grounded.template", "grounded 模式模板", "prompt", "string",
                    GROUNDED_TEMPLATE, "证据充分时使用的回答模板。", true, 20, false),
            new ConfigItemDefinition("prompt.hybrid.template", "hybrid 模式模板", "prompt", "string", HYBRID_TEMPLATE,
                    "证据部分相关时使用的回答模板。", true, 30, false),
            new ConfigItemDefinition("prompt.general.template", "general 模式模板", "prompt", "string",
                    GENERAL_TEMPLATE, "未检索到相关文档时使用的回答模板。", true, 40, false),
            new ConfigItemDefinition("prompt.refused.template", "refused 拒答文案", "prompt", "string", REFUSED_TEMPLATE,
                    "问题超出 Java 后端范围时返回的拒答文案。", true, 50, false),
            new ConfigItemDefinition("prompt.context.window-size", "多轮上下文窗口长度", "prompt", "number", "6",
                    "多轮对话时保留的历史消息条数。", true, 60, false),
            new ConfigItemDefinition("prompt.answer.max-length", "答案最大长度", "prompt", "number", "1200",
                    "生成答案允许的最大字符长度。", true, 70, false),

            new ConfigItemDefinition("system.knowledge-upload.enabled", "启用知识库上传功能", "system", "boolean", "true",
                    "控制后台是否开放知识库上传入口。", true, 10, false),
            new ConfigItemDefinition("system.feedback.enabled", "启用用户反馈功能", "system", "boolean", "true",
                    "控制前台是否展示点赞点踩与反馈入口。", true, 20, false),
            new ConfigItemDefinition("system.analytics.enabled", "启用数据分析面板", "system", "boolean", "true",
                    "控制后台是否展示数据分析与统计面板。", true, 30, false));

    private static final Map<String, ConfigGroupDefinition> GROUP_INDEX = GROUPS.stream()
            .collect(Collectors.toMap(ConfigGroupDefinition::key, Function.identity(), (left, right) -> left,
                    LinkedHashMap::new));

    private static final Map<String, ConfigItemDefinition> ITEM_INDEX = ITEMS.stream()
            .collect(Collectors.toMap(ConfigItemDefinition::key, Function.identity(), (left, right) -> left,
                    LinkedHashMap::new));

    private SystemConfigCatalog() {
    }

    public static List<ConfigGroupDefinition> groups() {
        return GROUPS;
    }

    public static List<ConfigItemDefinition> items() {
        return ITEMS;
    }

    public static Optional<ConfigItemDefinition> findItem(String key) {
        return Optional.ofNullable(ITEM_INDEX.get(key));
    }

    public static Optional<ConfigGroupDefinition> findGroup(String key) {
        return Optional.ofNullable(GROUP_INDEX.get(key));
    }

    public static Map<String, List<ConfigItemDefinition>> itemsGrouped() {
        return ITEMS.stream().collect(Collectors.groupingBy(ConfigItemDefinition::groupKey,
                LinkedHashMap::new,
                Collectors.collectingAndThen(Collectors.toList(), list -> list.stream()
                        .sorted(Comparator.comparingInt(ConfigItemDefinition::sortOrder))
                        .toList())));
    }
}
