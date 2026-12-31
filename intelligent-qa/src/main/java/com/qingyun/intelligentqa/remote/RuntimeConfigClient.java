package com.qingyun.intelligentqa.remote;

import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * 从 system-config 的内部机器接口拉取运行时配置。
 *
 * <p>令牌为空时直接视为不可用，由调用方回退到缓存或本地配置。</p>
 */
@Component
public class RuntimeConfigClient {

    private static final Logger log = LoggerFactory.getLogger(RuntimeConfigClient.class);
    static final String TOKEN_HEADER = "X-Internal-Token";

    private final RestClient restClient;
    private final String internalToken;

    public RuntimeConfigClient(
            @Value("${app.runtime-config.base-url:http://localhost:8080}") String baseUrl,
            @Value("${app.internal.token:}") String internalToken,
            @Value("${app.runtime-config.connect-timeout-ms:2000}") long connectTimeoutMs,
            @Value("${app.runtime-config.read-timeout-ms:3000}") long readTimeoutMs) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.internalToken = internalToken;
    }

    public Optional<RuntimeConfigSnapshot> fetch() {
        if (!StringUtils.hasText(internalToken)) {
            log.warn("app.internal.token 未配置，跳过拉取 system-config 运行时配置，使用本地配置");
            return Optional.empty();
        }
        try {
            RuntimeConfigSnapshot snapshot = restClient.get()
                    .uri("/api/internal/assistant-runtime-config")
                    .header(TOKEN_HEADER, internalToken)
                    .retrieve()
                    .body(RuntimeConfigSnapshot.class);
            return Optional.ofNullable(snapshot);
        } catch (RuntimeException exception) {
            // 只记录异常类型与消息，不记录请求头，避免令牌进入日志。
            log.warn("拉取 system-config 运行时配置失败，将回退缓存或本地配置: {}",
                    exception.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
