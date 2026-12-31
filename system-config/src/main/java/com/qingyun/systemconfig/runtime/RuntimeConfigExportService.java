package com.qingyun.systemconfig.runtime;

import com.qingyun.systemconfig.configcatalog.ConfigItemDefinition;
import com.qingyun.systemconfig.configcatalog.SystemConfigCatalog;
import com.qingyun.systemconfig.model.SystemConfigItem;
import com.qingyun.systemconfig.repository.SystemConfigRepository;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 把 system_config 中的固定目录项组装成问答侧可消费的只读快照。
 *
 * <p>缺项、非法值或明确停用的项回退到目录默认值，保证机器接口永远返回
 * 一个结构完整、可安全解析的快照。</p>
 */
@Service
public class RuntimeConfigExportService {

    private final SystemConfigRepository systemConfigRepository;

    public RuntimeConfigExportService(SystemConfigRepository systemConfigRepository) {
        this.systemConfigRepository = systemConfigRepository;
    }

    public AssistantRuntimeConfigPayload snapshot() {
        Map<String, SystemConfigItem> items = systemConfigRepository.findAll().stream()
                .collect(Collectors.toMap(SystemConfigItem::getConfigKey, Function.identity(), (left, right) -> left));

        return new AssistantRuntimeConfigPayload(
                new AssistantRuntimeConfigPayload.ModelConfig(
                        stringValue(items, "model.llm.model-id"),
                        stringValue(items, "model.llm.api-base-url"),
                        stringValue(items, "model.llm.api-key"),
                        booleanValue(items, "model.llm.thinking-enabled"),
                        intValue(items, "model.llm.max-output-tokens"),
                        doubleValue(items, "model.llm.temperature"),
                        stringValue(items, "model.embedding.name"),
                        intValue(items, "model.embedding.dimension"),
                        stringValue(items, "model.embedding.api-url")),
                new AssistantRuntimeConfigPayload.RetrievalConfig(
                        intValue(items, "retrieval.keyword.top-k"),
                        intValue(items, "retrieval.semantic.top-k"),
                        doubleValue(items, "retrieval.hybrid.weight"),
                        doubleValue(items, "retrieval.similarity-threshold"),
                        intValue(items, "retrieval.min-recall-count"),
                        doubleValue(items, "retrieval.gate.high-threshold"),
                        doubleValue(items, "retrieval.gate.low-threshold")),
                new AssistantRuntimeConfigPayload.PromptConfig(
                        stringValue(items, "prompt.system.template"),
                        stringValue(items, "prompt.grounded.template"),
                        stringValue(items, "prompt.hybrid.template"),
                        stringValue(items, "prompt.general.template"),
                        stringValue(items, "prompt.refused.template"),
                        intValue(items, "prompt.context.window-size"),
                        intValue(items, "prompt.answer.max-length")),
                new AssistantRuntimeConfigPayload.SystemSwitchConfig(
                        booleanValue(items, "system.knowledge-upload.enabled"),
                        booleanValue(items, "system.feedback.enabled"),
                        booleanValue(items, "system.analytics.enabled")));
    }

    private String stringValue(Map<String, SystemConfigItem> items, String key) {
        String value = usableValue(items, key);
        if (StringUtils.hasText(value)) {
            return value;
        }
        return defaultValue(key);
    }

    private int intValue(Map<String, SystemConfigItem> items, String key) {
        try {
            return Integer.parseInt(stringValue(items, key).trim());
        } catch (NumberFormatException exception) {
            return Integer.parseInt(defaultValue(key));
        }
    }

    private double doubleValue(Map<String, SystemConfigItem> items, String key) {
        try {
            return Double.parseDouble(stringValue(items, key).trim());
        } catch (NumberFormatException exception) {
            return Double.parseDouble(defaultValue(key));
        }
    }

    private boolean booleanValue(Map<String, SystemConfigItem> items, String key) {
        String value = stringValue(items, key).trim();
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        return Boolean.parseBoolean(defaultValue(key));
    }

    private String usableValue(Map<String, SystemConfigItem> items, String key) {
        SystemConfigItem item = items.get(key);
        if (item == null || !item.isEnabled() || !StringUtils.hasText(item.getConfigValue())) {
            return null;
        }
        return item.getConfigValue();
    }

    private String defaultValue(String key) {
        return SystemConfigCatalog.findItem(key)
                .map(ConfigItemDefinition::defaultValue)
                .orElse("");
    }
}
