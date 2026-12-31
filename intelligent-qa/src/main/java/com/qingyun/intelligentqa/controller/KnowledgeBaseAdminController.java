package com.qingyun.intelligentqa.controller;

import com.qingyun.intelligentqa.api.admin.KbChunkResponse;
import com.qingyun.intelligentqa.api.admin.KbDocumentResponse;
import com.qingyun.intelligentqa.api.admin.KbPageResponse;
import com.qingyun.intelligentqa.kb.KbChunk;
import com.qingyun.intelligentqa.kb.KbDocument;
import com.qingyun.intelligentqa.kb.KbPageResult;
import com.qingyun.intelligentqa.kb.KnowledgeBaseService;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * 供 system-config 管理端页面调用的知识库接口，使用 X-Internal-Token 鉴权。
 */
@RestController
@RequestMapping("/api/admin/kb")
public class KnowledgeBaseAdminController {

    private final KnowledgeBaseService knowledgeBaseService;

    public KnowledgeBaseAdminController(KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
    }

    @GetMapping("/documents")
    public KbPageResponse<KbDocumentResponse> documents(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q) {
        KbPageResult<KbDocument> result = knowledgeBaseService.listDocuments(status, category, q, page, size);
        List<KbDocumentResponse> items = result.items().stream().map(KbDocumentResponse::from).toList();
        return new KbPageResponse<>(items, result.total(), result.page(), result.size());
    }

    @PostMapping(path = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public KbDocumentResponse upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam String title,
            @RequestParam(defaultValue = "other") String category,
            @RequestParam(required = false) String sourceUrl,
            @RequestHeader(value = "X-Admin-Username", required = false) String operatorName,
            @RequestHeader(value = "X-Admin-User-Id", required = false) Long operatorId) {
        try {
            KbDocument document = knowledgeBaseService.upload(
                    title, category, sourceUrl, file.getOriginalFilename(), file.getBytes(), operatorName, operatorId);
            return KbDocumentResponse.from(document);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取上传文件失败");
        }
    }

    @GetMapping("/documents/{id}")
    public KbDocumentResponse document(@PathVariable long id) {
        return KbDocumentResponse.from(knowledgeBaseService.getDocument(id));
    }

    @GetMapping("/documents/{id}/chunks")
    public KbPageResponse<KbChunkResponse> chunks(
            @PathVariable long id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        KbPageResult<KbChunk> result = knowledgeBaseService.listChunks(id, page, size);
        List<KbChunkResponse> items = result.items().stream().map(KbChunkResponse::from).toList();
        return new KbPageResponse<>(items, result.total(), result.page(), result.size());
    }

    @PostMapping("/documents/{id}/reindex")
    public KbDocumentResponse reindex(
            @PathVariable long id,
            @RequestHeader(value = "X-Admin-User-Id", required = false) Long operatorId) {
        return KbDocumentResponse.from(knowledgeBaseService.reindex(id, operatorId));
    }

    @DeleteMapping("/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<Void> delete(@PathVariable long id) {
        knowledgeBaseService.deleteDocument(id);
        return ResponseEntity.noContent().build();
    }
}
