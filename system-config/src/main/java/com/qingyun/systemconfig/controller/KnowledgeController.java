package com.qingyun.systemconfig.controller;

import com.qingyun.framework.security.LoginUser;
import com.qingyun.framework.web.SessionConstants;
import com.qingyun.systemconfig.knowledge.KbChunkPage;
import com.qingyun.systemconfig.knowledge.KbDocumentPage;
import com.qingyun.systemconfig.knowledge.KbDocumentView;
import com.qingyun.systemconfig.knowledge.KnowledgeAdminClient;
import com.qingyun.systemconfig.service.OperationLogService;
import jakarta.servlet.http.HttpSession;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/knowledge")
public class KnowledgeController {

    private static final List<CategoryOption> CATEGORIES = List.of(
            new CategoryOption("spring-boot", "Spring Boot"),
            new CategoryOption("spring", "Spring Framework"),
            new CategoryOption("mybatis", "MyBatis"),
            new CategoryOption("rocketmq", "RocketMQ"),
            new CategoryOption("redis", "Redis"),
            new CategoryOption("mysql", "MySQL"),
            new CategoryOption("other", "其他"));

    private static final List<String> STATUSES = List.of("PENDING", "PARSING", "READY", "FAILED");

    private final KnowledgeAdminClient knowledgeAdminClient;
    private final OperationLogService operationLogService;

    public KnowledgeController(KnowledgeAdminClient knowledgeAdminClient,
            OperationLogService operationLogService) {
        this.knowledgeAdminClient = knowledgeAdminClient;
        this.operationLogService = operationLogService;
    }

    @GetMapping
    public String list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            Model model) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(50, Math.max(1, size));
        KbDocumentPage documentPage;
        try {
            documentPage = knowledgeAdminClient.listDocuments(safePage, safeSize, status, category, q);
        } catch (RuntimeException exception) {
            model.addAttribute("errorMessage", resolveError(exception));
            documentPage = new KbDocumentPage(List.of(), 0, safePage, safeSize);
        }

        model.addAttribute("documentPage", documentPage);
        model.addAttribute("documents", documentPage.items());
        model.addAttribute("total", documentPage.total());
        model.addAttribute("page", safePage);
        model.addAttribute("size", safeSize);
        model.addAttribute("totalPages", totalPages(documentPage.total(), safeSize));
        model.addAttribute("filterStatus", status == null ? "" : status);
        model.addAttribute("filterCategory", category == null ? "" : category);
        model.addAttribute("filterQuery", q == null ? "" : q);
        model.addAttribute("statusOptions", STATUSES);
        model.addAttribute("categoryOptions", CATEGORIES);
        model.addAttribute("categoryLabels", categoryLabels());
        return "knowledge";
    }

    @GetMapping("/{id}")
    public String detail(
            @PathVariable long id,
            @RequestParam(defaultValue = "1") int chunkPage,
            @RequestParam(defaultValue = "10") int chunkSize,
            Model model,
            RedirectAttributes redirectAttributes) {
        int safePage = Math.max(1, chunkPage);
        int safeSize = Math.min(50, Math.max(1, chunkSize));
        try {
            KbDocumentView document = knowledgeAdminClient.getDocument(id);
            KbChunkPage chunks = knowledgeAdminClient.listChunks(id, safePage, safeSize);
            model.addAttribute("document", document);
            model.addAttribute("chunkPage", chunks);
            model.addAttribute("chunks", chunks.items());
            model.addAttribute("total", chunks.total());
            model.addAttribute("page", safePage);
            model.addAttribute("size", safeSize);
            model.addAttribute("totalPages", totalPages(chunks.total(), safeSize));
            model.addAttribute("categoryLabels", categoryLabels());
            return "knowledge-detail";
        } catch (RuntimeException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", resolveError(exception));
            return "redirect:/knowledge";
        }
    }

    @PostMapping("/upload")
    public String upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam String title,
            @RequestParam(defaultValue = "other") String category,
            @RequestParam(required = false) String sourceUrl,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        LoginUser currentUser = currentUser(session);
        if (file.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "请选择要上传的 .md / .txt 文件");
            return "redirect:/knowledge";
        }
        try {
            KbDocumentView document = knowledgeAdminClient.upload(
                    file, title, category, sourceUrl, currentUser.id(), currentUser.username());
            operationLogService.record(currentUser.id(), "KB_DOCUMENT", "UPLOAD",
                    "上传知识库文档：" + document.title() + "（ID " + document.id() + "）");
            redirectAttributes.addFlashAttribute("message",
                    "上传完成，文档状态：" + document.status() + "，切片数：" + document.chunkCount());
            return "redirect:/knowledge/" + document.id();
        } catch (RuntimeException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", resolveError(exception));
            return "redirect:/knowledge";
        }
    }

    @PostMapping("/{id}/reindex")
    public String reindex(
            @PathVariable long id,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        LoginUser currentUser = currentUser(session);
        try {
            KbDocumentView document = knowledgeAdminClient.reindex(id, currentUser.id());
            operationLogService.record(currentUser.id(), "KB_DOCUMENT", "REINDEX",
                    "重建知识库文档索引：" + document.title() + "（ID " + id + "）");
            redirectAttributes.addFlashAttribute("message",
                    "重建完成，状态：" + document.status() + "，切片数：" + document.chunkCount());
        } catch (RuntimeException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", resolveError(exception));
        }
        return "redirect:/knowledge/" + id;
    }

    @PostMapping("/{id}/delete")
    public String delete(
            @PathVariable long id,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        LoginUser currentUser = currentUser(session);
        try {
            knowledgeAdminClient.delete(id);
            operationLogService.record(currentUser.id(), "KB_DOCUMENT", "DELETE",
                    "删除知识库文档：ID " + id);
            redirectAttributes.addFlashAttribute("message", "文档已删除（软删，切片同步标记删除）");
        } catch (RuntimeException exception) {
            redirectAttributes.addFlashAttribute("errorMessage", resolveError(exception));
        }
        return "redirect:/knowledge";
    }

    private LoginUser currentUser(HttpSession session) {
        return (LoginUser) session.getAttribute(SessionConstants.LOGIN_USER);
    }

    private int totalPages(long total, int size) {
        if (total <= 0) {
            return 0;
        }
        return (int) ((total + size - 1) / size);
    }

    private Map<String, String> categoryLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (CategoryOption option : CATEGORIES) {
            labels.put(option.value(), option.label());
        }
        return labels;
    }

    private String resolveError(RuntimeException exception) {
        if (exception instanceof RestClientResponseException responseException) {
            int status = responseException.getStatusCode().value();
            if (status == 409) {
                return "该文档已存在（内容哈希相同），请勿重复上传。";
            }
            if (status == 400) {
                return "上传内容不符合要求：仅支持 .md / .txt，标题必填，单个文件不超过 10 MB。";
            }
            if (status == 404) {
                return "文档不存在或已删除。";
            }
            return "知识库服务返回异常（HTTP " + status + "）。";
        }
        if (exception instanceof UncheckedIOException) {
            return "读取上传文件失败，请重试。";
        }
        if (exception instanceof IllegalArgumentException) {
            return exception.getMessage();
        }
        return "知识库服务暂不可用，请确认 intelligent-qa 已启动（:8082）。";
    }

    private record CategoryOption(String value, String label) {
    }
}
