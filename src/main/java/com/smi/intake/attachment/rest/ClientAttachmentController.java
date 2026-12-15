package com.smi.intake.attachment.rest;

import com.smi.intake.attachment.dao.entity.Attachment;
import com.smi.intake.attachment.svc.AttachmentService;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Загрузка, скачивание и удаление вложений со стороны клиента. */
@RestController
@RequestMapping("/api/v1/client/requests/{requestId}/attachments")
@RequiredArgsConstructor
public class ClientAttachmentController {

    private final AttachmentService attachmentService;
    private final AuditService auditService;

    /** Проверяет файл и сохраняет его как вложение черновика. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AttachmentResponse upload(@PathVariable UUID requestId,
                                     @AuthenticationPrincipal AuthUser user,
                                     @RequestPart("file") MultipartFile file) {
        return AttachmentResponse.from(attachmentService.upload(requestId, user, file));
    }

    /** Возвращает список вложений клиентской заявки. */
    @GetMapping
    public List<AttachmentResponse> findAll(@PathVariable UUID requestId,
                                            @AuthenticationPrincipal AuthUser user) {
        return attachmentService.findAll(requestId, user).stream()
                .map(AttachmentResponse::from)
                .toList();
    }

    /** Выдаёт файл из заявки, доступной клиентской сессии. */
    @GetMapping("/{attachmentId}")
    public ResponseEntity<byte[]> download(@PathVariable UUID requestId,
                                           @PathVariable UUID attachmentId,
                                           @AuthenticationPrincipal AuthUser user) {
        var download = attachmentService.download(requestId, attachmentId, user);
        auditService.record(
                AuditEventType.ATTACHMENT_DOWNLOADED,
                AuditTargetType.ATTACHMENT,
                attachmentId,
                "requestId=" + requestId
        );
        Attachment attachment = download.attachment();

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(attachment.getOriginalFilename(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(attachment.getFileType().getMediaType()))
                .contentLength(download.content().length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(download.content());
    }

    /** Удаляет вложение из черновика. */
    @DeleteMapping("/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID requestId,
                       @PathVariable UUID attachmentId,
                       @AuthenticationPrincipal AuthUser user) {
        attachmentService.delete(requestId, attachmentId, user);
    }

    /** Метаданные вложения для API. */
    public record AttachmentResponse(
            UUID id,
            String filename,
            String mediaType,
            long size,
            String sha256,
            Instant createdAt
    ) {
        static AttachmentResponse from(Attachment attachment) {
            return new AttachmentResponse(
                    attachment.getId(),
                    attachment.getOriginalFilename(),
                    attachment.getFileType().getMediaType(),
                    attachment.getSizeBytes(),
                    attachment.getSha256(),
                    attachment.getCreatedAt()
            );
        }
    }
}
