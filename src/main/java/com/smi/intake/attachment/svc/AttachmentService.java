package com.smi.intake.attachment.svc;

import com.smi.intake.attachment.constants.AttachmentType;
import com.smi.intake.attachment.dao.entity.Attachment;
import com.smi.intake.attachment.dao.repo.AttachmentRepository;
import com.smi.intake.attachment.scanner.MalwareScanner;
import com.smi.intake.attachment.storage.AttachmentDeletionQueue;
import com.smi.intake.attachment.storage.AttachmentStorage;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.request.constants.SubmissionStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Проверяет загрузки и ограничивает доступ сессией одной заявки. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentService {

    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024;
    private static final int MAX_FILES = 5;

    private static final Set<String> DANGEROUS_INNER_EXTENSIONS = Set.of(
            "exe", "com", "bat", "cmd", "sh", "js", "jar", "php", "html", "htm", "svg"
    );

    private final AttachmentRepository attachmentRepository;
    private final IntakeRequestRepository requestRepository;
    private final AttachmentStorage storage;
    private final AttachmentDeletionQueue deletionQueue;
    private final MalwareScanner malwareScanner;
    private final AuditService auditService;

    /** Проверяет файл и сохраняет его как вложение черновика. */
    @Transactional
    public Attachment upload(UUID requestId, AuthUser user, MultipartFile file) {
        IntakeRequest request = getDraftForUpdate(requestId, user);

        if (attachmentRepository.countByRequest_Id(requestId) >= MAX_FILES) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Maximum number of attachments reached");
        }

        byte[] content = readAndValidateSize(file);
        String filename = normalizeFilename(file.getOriginalFilename());
        AttachmentType fileType = validateFileType(filename, file.getContentType(), content);

        // До вердикта файл доступен только обработчику загрузки.
        if (malwareScanner.isMalicious(content)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Malicious file detected");
        }

        String storageKey = UUID.randomUUID().toString();
        deleteOnRollback(storageKey);
        storage.save(storageKey, content);

        Attachment attachment = attachmentRepository.save(new Attachment(
                request, filename, storageKey, fileType, content.length, sha256(content)
        ));

        auditService.record(
                AuditEventType.ATTACHMENT_UPLOADED,
                AuditTargetType.ATTACHMENT,
                attachment.getId(),
                "requestId=" + requestId
        );

        return attachment;
    }

    /** Выдаёт метаданные вложений после проверки доступа к заявке. */
    @Transactional(readOnly = true)
    public List<Attachment> findAll(UUID requestId, AuthUser user) {
        requireRequest(requestId, user);
        return attachmentRepository.findAllByRequest_IdOrderByCreatedAtAsc(requestId);
    }

    /** Выдаёт файл из заявки, доступной клиентской сессии. */
    @Transactional(readOnly = true)
    public AttachmentDownload download(UUID requestId, UUID attachmentId, AuthUser user) {
        requireRequest(requestId, user);

        Attachment attachment = attachmentRepository.findByIdAndRequest_Id(attachmentId, requestId)
                .orElseThrow(() -> auditService.hiddenObject(
                        AuditTargetType.ATTACHMENT, attachmentId, "Attachment not found"
                ));

        return new AttachmentDownload(attachment, storage.load(attachment.getStorageKey()));
    }

    /** Убирает метаданные под блокировкой черновика и ставит файл в очередь. */
    @Transactional
    public void delete(UUID requestId, UUID attachmentId, AuthUser user) {
        getDraftForUpdate(requestId, user);

        Attachment attachment = attachmentRepository.findByIdAndRequest_Id(attachmentId, requestId)
                .orElseThrow(() -> auditService.hiddenObject(
                        AuditTargetType.ATTACHMENT, attachmentId, "Attachment not found"
                ));

        deletionQueue.enqueue(attachment.getStorageKey());
        attachmentRepository.delete(attachment);

        auditService.record(
                AuditEventType.ATTACHMENT_DELETED,
                AuditTargetType.ATTACHMENT,
                attachmentId,
                "requestId=" + requestId
        );
    }

    private void deleteOnRollback(String storageKey) {
        // Учитываем откат на commit, в том числе после записи аудита.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        storage.delete(storageKey);
                    } catch (RuntimeException e) {
                        log.warn("Could not remove rolled back attachment {}", storageKey, e);
                    }
                }
            }
        });
    }

    private IntakeRequest requireRequest(UUID requestId, AuthUser user) {
        checkSessionScope(requestId, user);

        return requestRepository.findForClient(requestId, user.getUserId())
                .orElseThrow(() -> notFound(requestId));
    }

    private IntakeRequest getDraftForUpdate(UUID requestId, AuthUser user) {
        checkSessionScope(requestId, user);

        IntakeRequest request = requestRepository.findForClientForUpdate(requestId, user.getUserId())
                .orElseThrow(() -> notFound(requestId));

        if (request.getSubmissionStatus() != SubmissionStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Submitted request cannot be modified");
        }

        return request;
    }

    private byte[] readAndValidateSize(MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "File is too large");
        }

        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private AttachmentType validateFileType(String filename, String contentType, byte[] content) {
        String extension = extension(filename);
        AttachmentType detected = AttachmentType.detect(content);

        if (detected == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported file type");
        }

        if (!detected.supportsExtension(extension)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "File extension does not match content");
        }

        if (contentType == null || !detected.supportsContentType(contentType)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content-Type does not match file content");
        }

        return detected;
    }

    private String normalizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filename is required");
        }

        String normalized = originalFilename.replace('\\', '/');
        normalized = normalized.substring(normalized.lastIndexOf('/') + 1).trim();

        if (normalized.isBlank() || normalized.indexOf('\0') >= 0 || normalized.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid filename");
        }

        rejectDangerousInnerExtension(normalized);

        return normalized;
    }

    private void rejectDangerousInnerExtension(String filename) {
        String[] parts = filename.toLowerCase(Locale.ROOT).split("\\.");

        for (int i = 1; i < parts.length - 1; i++) {
            if (DANGEROUS_INNER_EXTENSIONS.contains(parts[i])) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Suspicious filename");
            }
        }
    }

    private String extension(String filename) {
        int dot = filename.lastIndexOf('.');

        if (dot < 0 || dot == filename.length() - 1) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "File extension is required");
        }

        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void checkSessionScope(UUID requestId, AuthUser user) {
        if (!requestId.equals(user.getRequestId())) {
            throw notFound(requestId);
        }
    }

    private ResponseStatusException notFound(UUID requestId) {
        return auditService.hiddenObject(AuditTargetType.REQUEST, requestId, "Request not found");
    }

    /** Метаданные и байты для ответа скачивания. */
    public record AttachmentDownload(Attachment attachment, byte[] content) {
    }
}
