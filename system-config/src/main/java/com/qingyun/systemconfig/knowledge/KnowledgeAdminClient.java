package com.qingyun.systemconfig.knowledge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

/**
 * system-config 调用 intelligent-qa /api/admin/kb/** 的客户端。
 * 浏览器登录态只留在 system-config；转发时使用共享的内部令牌。
 */
@Service
public class KnowledgeAdminClient {

    public static final String TOKEN_HEADER = "X-Internal-Token";

    private final RestClient restClient;
    private final String internalToken;

    public KnowledgeAdminClient(
            @Value("${app.intelligent-qa-base-url:http://localhost:8082}") String assistantBaseUrl,
            @Value("${app.internal.token:}") String internalToken) {
        String baseUrl = assistantBaseUrl.endsWith("/")
                ? assistantBaseUrl.substring(0, assistantBaseUrl.length() - 1)
                : assistantBaseUrl;
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.internalToken = internalToken;
    }

    public KbDocumentPage listDocuments(int page, int size, String status, String category, String query) {
        KbDocumentPage response = restClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path("/api/admin/kb/documents")
                            .queryParam("page", page)
                            .queryParam("size", size);
                    if (StringUtils.hasText(status)) {
                        uriBuilder.queryParam("status", status);
                    }
                    if (StringUtils.hasText(category)) {
                        uriBuilder.queryParam("category", category);
                    }
                    if (StringUtils.hasText(query)) {
                        uriBuilder.queryParam("q", query);
                    }
                    return uriBuilder.build();
                })
                .header(TOKEN_HEADER, internalToken)
                .retrieve()
                .body(KbDocumentPage.class);
        return response == null ? new KbDocumentPage(List.of(), 0, page, size) : response;
    }

    public KbDocumentView getDocument(long id) {
        KbDocumentView response = restClient.get()
                .uri("/api/admin/kb/documents/{id}", id)
                .header(TOKEN_HEADER, internalToken)
                .retrieve()
                .body(KbDocumentView.class);
        if (response == null) {
            throw new IllegalStateException("知识库服务没有返回文档");
        }
        return response;
    }

    public KbChunkPage listChunks(long id, int page, int size) {
        KbChunkPage response = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/admin/kb/documents/{id}/chunks")
                        .queryParam("page", page)
                        .queryParam("size", size)
                        .build(id))
                .header(TOKEN_HEADER, internalToken)
                .retrieve()
                .body(KbChunkPage.class);
        return response == null ? new KbChunkPage(List.of(), 0, page, size) : response;
    }

    public KbDocumentView upload(
            MultipartFile file,
            String title,
            String category,
            String sourceUrl,
            Long operatorId,
            String operatorName) {
        try {
            byte[] bytes = file.getBytes();
            String filename = file.getOriginalFilename();
            MultipartBodyBuilder body = new MultipartBodyBuilder();
            body.part("file", new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            }).contentType(MediaType.APPLICATION_OCTET_STREAM);
            body.part("title", title);
            body.part("category", category == null ? "other" : category);
            if (StringUtils.hasText(sourceUrl)) {
                body.part("sourceUrl", sourceUrl);
            }
            RestClient.RequestBodySpec request = restClient.post()
                    .uri("/api/admin/kb/documents")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .header(TOKEN_HEADER, internalToken);
            if (operatorId != null) {
                request.header("X-Admin-User-Id", operatorId.toString());
            }
            if (StringUtils.hasText(operatorName)) {
                request.header("X-Admin-Username", operatorName);
            }
            KbDocumentView response = request.body(body.build()).retrieve().body(KbDocumentView.class);
            if (response == null) {
                throw new IllegalStateException("知识库服务没有返回上传结果");
            }
            return response;
        } catch (IOException exception) {
            throw new UncheckedIOException("读取上传文件失败", exception);
        }
    }

    public KbDocumentView reindex(long id, Long operatorId) {
        RestClient.RequestBodySpec request = restClient.post()
                .uri("/api/admin/kb/documents/{id}/reindex", id)
                .header(TOKEN_HEADER, internalToken);
        if (operatorId != null) {
            request.header("X-Admin-User-Id", operatorId.toString());
        }
        KbDocumentView response = request.retrieve().body(KbDocumentView.class);
        if (response == null) {
            throw new IllegalStateException("知识库服务没有返回重建结果");
        }
        return response;
    }

    public void delete(long id) {
        restClient.delete()
                .uri("/api/admin/kb/documents/{id}", id)
                .header(TOKEN_HEADER, internalToken)
                .retrieve()
                .toBodilessEntity();
    }
}
