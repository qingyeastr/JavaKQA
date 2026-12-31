package com.qingyun.intelligentqa.kb;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

/**
 * 知识库一期：上传 .md/.txt → 同步解析切片 → 列表 / 切片查看 → 重建 / 软删。
 * 向量化不在本服务内；embedding 列保留给后续阶段写入。
 */
@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);

    public static final Set<String> CATEGORIES = Set.of(
            "spring-boot", "spring", "mybatis", "rocketmq", "redis", "mysql", "other");
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("md", "txt");
    private static final long MAX_UPLOAD_BYTES = 10L * 1024 * 1024;

    private final KbDocumentRepository documentRepository;
    private final KbChunkRepository chunkRepository;
    private final KbIngestTaskRepository taskRepository;
    private final DocumentChunker chunker;
    private final TransactionTemplate transactionTemplate;
    private final Path uploadRoot;

    public KnowledgeBaseService(
            KbDocumentRepository documentRepository,
            KbChunkRepository chunkRepository,
            KbIngestTaskRepository taskRepository,
            DocumentChunker chunker,
            PlatformTransactionManager transactionManager,
            @Value("${app.kb.upload-dir:./data/kb}") String uploadDir) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.taskRepository = taskRepository;
        this.chunker = chunker;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public KbDocument upload(
            String title,
            String category,
            String sourceUrl,
            String originalFilename,
            byte[] bytes,
            String uploadedBy,
            Long operatorId) {
        String safeTitle = requireTitle(title);
        String safeCategory = normalizeCategory(category);
        String safeSourceUrl = normalizeSourceUrl(sourceUrl);
        String fileName = normalizeFileName(originalFilename);
        String extension = extensionOf(fileName);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅支持上传 .md / .txt 文档");
        }
        if (bytes == null || bytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "上传文件不能为空");
        }
        if (bytes.length > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "单个文件不能超过 10 MB");
        }

        String contentHash = sha256Hex(bytes);
        Optional<KbDocument> existing = documentRepository.findActiveByContentHash(contentHash);
        if (existing.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "该文档已存在（ID " + existing.get().id() + "），请勿重复上传");
        }

        String docKey = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        DocumentContent content = writeStoredFile(docKey, extension, bytes);
        KbDocument pending = new KbDocument(
                0L,
                docKey,
                safeTitle,
                safeCategory,
                "UPLOAD",
                safeSourceUrl,
                fileName,
                (long) bytes.length,
                content.storagePath(),
                contentHash,
                0,
                "PENDING",
                null,
                StringUtils.hasText(uploadedBy) ? uploadedBy.trim() : null,
                null,
                now,
                now);

        long id = documentRepository.insert(pending);
        KbDocument stored = requireActive(id);
        ingest(stored, "PARSE", operatorId);
        return requireActive(id);
    }

    public KbPageResult<KbDocument> listDocuments(
            String status,
            String category,
            String query,
            int page,
            int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        long total = documentRepository.count(status, category, query);
        List<KbDocument> items = documentRepository.findPage(
                status, category, query, safeSize, (safePage - 1) * safeSize);
        return new KbPageResult<>(items, total, safePage, safeSize);
    }

    public KbDocument getDocument(long id) {
        return requireActive(id);
    }

    public KbPageResult<KbChunk> listChunks(long id, int page, int size) {
        requireActive(id);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        long total = chunkRepository.count(id);
        List<KbChunk> items = chunkRepository.findPage(id, safeSize, (safePage - 1) * safeSize);
        return new KbPageResult<>(items, total, safePage, safeSize);
    }

    public KbDocument reindex(long id, Long operatorId) {
        KbDocument document = requireActive(id);
        ingest(document, "REINDEX", operatorId);
        return requireActive(id);
    }

    @Transactional
    public void deleteDocument(long id) {
        requireActive(id);
        LocalDateTime now = LocalDateTime.now();
        documentRepository.markDeleted(id, now);
        chunkRepository.softDeleteByDocumentId(id, now);
    }

    private void ingest(KbDocument document, String taskType, Long operatorId) {
        LocalDateTime startedAt = LocalDateTime.now();
        documentRepository.markParsing(document.id(), startedAt);
        long taskId = taskRepository.start(document.id(), taskType, operatorId, startedAt);
        try {
            Path storedFile = resolveStoredPath(document.storagePath());
            byte[] bytes = Files.readAllBytes(storedFile);
            String text = new String(bytes, StandardCharsets.UTF_8);
            List<DocumentChunker.Chunk> chunks = chunker.split(text);
            if (chunks.isEmpty()) {
                throw new IllegalArgumentException("文档没有可切片的正文内容");
            }

            transactionTemplate.executeWithoutResult(status -> {
                chunkRepository.deleteByDocumentId(document.id());
                int chunkIndex = 0;
                for (DocumentChunker.Chunk chunk : chunks) {
                    chunkRepository.insert(
                            document.id(), chunkIndex++, chunk.sectionTitle(), chunk.content(), startedAt);
                }
                LocalDateTime finishedAt = LocalDateTime.now();
                documentRepository.markReady(document.id(), chunks.size(), finishedAt);
                taskRepository.finish(taskId, "SUCCESS", null, finishedAt);
            });
        } catch (Exception exception) {
            String message = safeMessage(exception);
            LocalDateTime finishedAt = LocalDateTime.now();
            documentRepository.markFailed(document.id(), message, finishedAt);
            taskRepository.finish(taskId, "FAILED", message, finishedAt);
            log.warn("知识库入库失败 documentId={} taskType={} reason={}", document.id(), taskType, message);
        }
    }

    private KbDocument requireActive(long id) {
        return documentRepository.findActiveById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文档不存在"));
    }

    private DocumentContent writeStoredFile(String docKey, String extension, byte[] bytes) {
        String relativePath = docKey + "." + extension;
        Path target = uploadRoot.resolve(relativePath).normalize();
        if (!target.startsWith(uploadRoot)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "非法的上传路径");
        }
        try {
            Files.createDirectories(uploadRoot);
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            return new DocumentContent(relativePath);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "上传文件保存失败");
        }
    }

    private Path resolveStoredPath(String storagePath) {
        if (!StringUtils.hasText(storagePath)) {
            throw new IllegalArgumentException("文档缺少原件路径");
        }
        Path path = uploadRoot.resolve(storagePath).normalize();
        if (!path.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("文档原件路径非法");
        }
        return path;
    }

    private String requireTitle(String title) {
        if (!StringUtils.hasText(title)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文档标题不能为空");
        }
        String trimmed = title.trim();
        if (trimmed.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文档标题不能超过 200 个字符");
        }
        return trimmed;
    }

    private String normalizeCategory(String category) {
        String value = StringUtils.hasText(category) ? category.trim().toLowerCase(Locale.ROOT) : "other";
        if (!CATEGORIES.contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的技术分类：" + category);
        }
        return value;
    }

    private String normalizeSourceUrl(String sourceUrl) {
        if (!StringUtils.hasText(sourceUrl)) {
            return null;
        }
        String trimmed = sourceUrl.trim();
        if (trimmed.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "原始链接不能超过 500 个字符");
        }
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "原始链接格式不正确");
        }
        String scheme = uri.getScheme();
        boolean httpOrHttps = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
        if (!httpOrHttps || !StringUtils.hasText(uri.getHost())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "原始链接仅支持 http 或 https 地址");
        }
        return trimmed;
    }

    private String normalizeFileName(String originalFilename) {
        if (!StringUtils.hasText(originalFilename)) {
            return "";
        }
        return Paths.get(originalFilename).getFileName().toString();
    }

    private String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", exception);
        }
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (!StringUtils.hasText(message)) {
            return exception.getClass().getSimpleName();
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }

    private record DocumentContent(String storagePath) {
    }
}
