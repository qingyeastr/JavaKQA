package com.qingyun.intelligentqa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.qingyun.intelligentqa.api.assistant.AssistantRuntimeConfigResponse;
import com.qingyun.intelligentqa.remote.RuntimeConfigClient;
import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import com.qingyun.intelligentqa.service.AssistantRuntimeConfigService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "app.internal.token=test-token",
        "app.runtime-config.refresh-interval-ms=3600000"
})
class AssistantRuntimeConfigServiceTests {

    @Autowired
    private AssistantRuntimeConfigService runtimeConfigService;

    @MockitoBean
    private RuntimeConfigClient runtimeConfigClient;

    @Test
    void shouldMoveFromRemoteToCachedAndKeepTheLastSuccessfulSnapshot() {
        RuntimeConfigSnapshot remote = new RuntimeConfigSnapshot(
                new RuntimeConfigSnapshot.ModelConfig(
                        "deepseek-chat", "https://api.deepseek.com", "sk-test-remote", false, 2048, 0.2,
                        "bge-m3", 1024, "http://localhost:11434/v1/embeddings"),
                new RuntimeConfigSnapshot.RetrievalConfig(5, 4, 0.5, 0.7, 2, 0.8, 0.4),
                new RuntimeConfigSnapshot.PromptConfig(
                        "system", "grounded", "hybrid", "general", "refused", 8, 900),
                new RuntimeConfigSnapshot.SystemSwitchConfig(true, false, true));

        when(runtimeConfigClient.fetch()).thenReturn(Optional.of(remote));
        runtimeConfigService.refresh();

        AssistantRuntimeConfigResponse fromRemote = runtimeConfigService.getRuntimeConfig();
        assertEquals("remote", fromRemote.source());
        assertEquals("deepseek-chat", fromRemote.model().modelId());
        assertTrue(fromRemote.model().apiKeyConfigured());
        assertEquals(0.8, fromRemote.retrieval().gateHighThreshold());

        when(runtimeConfigClient.fetch()).thenReturn(Optional.empty());
        runtimeConfigService.refresh();

        AssistantRuntimeConfigResponse fromCache = runtimeConfigService.getRuntimeConfig();
        assertEquals("cached", fromCache.source());
        assertEquals("deepseek-chat", fromCache.model().modelId());
        assertEquals(5, fromCache.retrieval().keywordTopK());
        assertTrue(fromCache.model().apiKeyConfigured());
    }
}
