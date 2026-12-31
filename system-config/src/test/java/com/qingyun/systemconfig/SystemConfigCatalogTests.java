package com.qingyun.systemconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.qingyun.systemconfig.configcatalog.SystemConfigCatalog;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SystemConfigCatalogTests {

    @Test
    void shouldKeepOnlyTheTwentySixKeysInTheCurrentLedger() {
        Set<String> keys = SystemConfigCatalog.items().stream()
                .map(item -> item.key())
                .collect(Collectors.toSet());

        assertEquals(26, keys.size());
        assertTrue(keys.contains("retrieval.gate.high-threshold"));
        assertTrue(keys.contains("prompt.grounded.template"));
        assertTrue(keys.contains("prompt.hybrid.template"));
        assertTrue(keys.contains("model.llm.thinking-enabled"));

        assertFalse(keys.contains("retrieval.rerank.enabled"));
        assertFalse(keys.contains("retrieval.rerank.top-n"));
        assertFalse(keys.contains("prompt.query-rewrite.enabled"));
        assertFalse(keys.contains("prompt.reference.enabled"));
        assertFalse(keys.contains("system.sensitive-filter.enabled"));
    }

    @Test
    void shouldUseTheAcceptedDefaults() {
        assertEquals("deepseek-flash", SystemConfigCatalog.findItem("model.llm.model-id").orElseThrow().defaultValue());
        assertEquals("https://api.deepseek.com",
                SystemConfigCatalog.findItem("model.llm.api-base-url").orElseThrow().defaultValue());
        assertEquals("bge-m3", SystemConfigCatalog.findItem("model.embedding.name").orElseThrow().defaultValue());
        assertEquals("1024", SystemConfigCatalog.findItem("model.embedding.dimension").orElseThrow().defaultValue());
    }
}
