package com.qingyun.intelligentqa.llm;

import com.qingyun.intelligentqa.remote.RuntimeConfigSnapshot;
import com.qingyun.intelligentqa.service.AssistantRuntimeConfigService;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * DeepSeek 的 OpenAI 兼容非流式对话客户端。
 */
@Component
public class ChatModelClient {

    private static final String PLACEHOLDER_KEY = "sk-replace-with-real-key";

    private final AssistantRuntimeConfigService runtimeConfigService;
    private final long timeoutMs;

    public ChatModelClient(
            AssistantRuntimeConfigService runtimeConfigService,
            @Value("${model.llm.timeout-ms:30000}") long timeoutMs) {
        this.runtimeConfigService = runtimeConfigService;
        this.timeoutMs = timeoutMs;
    }

    public ChatModelResult complete(String systemPrompt, String question) {
        RuntimeConfigSnapshot.ModelConfig model = runtimeConfigService.getSnapshot().model();
        if (!StringUtils.hasText(model.apiKey()) || PLACEHOLDER_KEY.equals(model.apiKey().trim())) {
            throw new ChatModelException("MODEL_AUTH_FAILED", "模型配置无效，请联系管理员");
        }

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));
        RestClient restClient = RestClient.builder()
                .baseUrl(normalizeBaseUrl(model.apiBaseUrl()))
                .requestFactory(requestFactory)
                .build();

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model.modelId());
        requestBody.put("stream", false);
        requestBody.put("temperature", model.temperature());
        requestBody.put("max_tokens", model.maxOutputTokens());
        requestBody.put("thinking", Map.of("type", model.thinkingEnabled() ? "enabled" : "disabled"));
        requestBody.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", question)));

        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + model.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
        } catch (RestClientResponseException exception) {
            throw mapHttpError(exception.getStatusCode().value());
        } catch (ResourceAccessException exception) {
            throw isTimeout(exception)
                    ? new ChatModelException("MODEL_TIMEOUT", "模型响应超时，请稍后重试")
                    : new ChatModelException("MODEL_ERROR", "模型暂时不可用，请稍后重试");
        } catch (RestClientException exception) {
            throw new ChatModelException("MODEL_ERROR", "模型暂时不可用，请稍后重试");
        }

        return parseResponse(response, model.modelId());
    }

    private ChatModelResult parseResponse(Map<String, Object> response, String configuredModelId) {
        if (response == null) {
            throw new ChatModelException("MODEL_ERROR", "模型暂时不可用，请稍后重试");
        }
        Object choicesObject = response.get("choices");
        if (!(choicesObject instanceof List<?> choices) || choices.isEmpty()
                || !(choices.get(0) instanceof Map<?, ?> choice)
                || !(choice.get("message") instanceof Map<?, ?> message)
                || !(message.get("content") instanceof String content)
                || !StringUtils.hasText(content)) {
            throw new ChatModelException("MODEL_ERROR", "模型暂时不可用，请稍后重试");
        }

        Map<?, ?> usage = response.get("usage") instanceof Map<?, ?> value ? value : Map.of();
        String modelId = response.get("model") instanceof String value && StringUtils.hasText(value)
                ? value
                : configuredModelId;
        return new ChatModelResult(
                content,
                intValue(usage.get("prompt_tokens")),
                intValue(usage.get("completion_tokens")),
                modelId);
    }

    static boolean isTimeout(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException
                    || cause instanceof HttpTimeoutException
                    || cause instanceof TimeoutException) {
                return true;
            }
        }
        return false;
    }

    static ChatModelException mapHttpError(int status) {
        if (status == 401 || status == 403) {
            return new ChatModelException("MODEL_AUTH_FAILED", "模型配置无效，请联系管理员");
        }
        if (status == 429) {
            return new ChatModelException("MODEL_RATE_LIMITED", "当前请求较多，请稍后再试");
        }
        return new ChatModelException("MODEL_ERROR", "模型暂时不可用，请稍后重试");
    }

    private int intValue(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private String normalizeBaseUrl(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
