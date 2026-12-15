package com.smi.intake.review.rest;

import com.smi.intake.attachment.dao.entity.Attachment;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.request.constants.ReviewStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.review.svc.ReviewerRequestService;
import com.smi.intake.review.svc.ReviewerRequestService.CommentView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** API назначенных заявок, комментариев и вложений для reviewer. */
@RestController
@RequestMapping("/api/v1/reviewer/requests")
@RequiredArgsConstructor
public class ReviewerRequestController {

    private final ReviewerRequestService requestService;
    private final AuditService auditService;

    /** Показывает reviewer назначенные отправленные заявки. */
    @GetMapping
    public List<RequestListItem> findAll(@AuthenticationPrincipal AuthUser user) {
        return requestService.findAll(user).stream()
                .map(RequestListItem::from)
                .toList();
    }

    /** Возвращает карточку назначенной заявки и фиксирует просмотр. */
    @GetMapping("/{id}")
    public RequestResponse find(@PathVariable UUID id, @AuthenticationPrincipal AuthUser user) {
        IntakeRequest request = requestService.find(id, user);

        auditService.record(
                AuditEventType.REQUEST_VIEWED,
                AuditTargetType.REQUEST,
                id
        );

        return RequestResponse.from(request);
    }

    /** Меняет статус и фиксирует переход в аудите. */
    @PutMapping("/{id}/review-status")
    public RequestResponse changeStatus(@PathVariable UUID id,
                                        @AuthenticationPrincipal AuthUser user,
                                        @Valid @RequestBody ChangeStatusRequest body) {
        return RequestResponse.from(requestService.changeStatus(id, user, body.status()));
    }

    /** Возвращает служебные комментарии в порядке создания. */
    @GetMapping("/{id}/comments")
    public List<CommentView> findComments(@PathVariable UUID id,
                                              @AuthenticationPrincipal AuthUser user) {
        return requestService.findComments(id, user);
    }

    /** Сохраняет служебный комментарий reviewer. */
    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentView addComment(@PathVariable UUID id,
                                      @AuthenticationPrincipal AuthUser user,
                                      @Valid @RequestBody AddCommentRequest body) {
        return requestService.addComment(id, user, body.body());
    }

    /** Возвращает метаданные файлов назначенной заявки. */
    @GetMapping("/{id}/attachments")
    public List<AttachmentResponse> findAttachments(@PathVariable UUID id,
                                                    @AuthenticationPrincipal AuthUser user) {
        return requestService.findAttachments(id, user).stream()
                .map(AttachmentResponse::from)
                .toList();
    }

    /** Выдаёт файл из назначенной заявки. */
    @GetMapping("/{id}/attachments/{attachmentId}")
    public ResponseEntity<byte[]> downloadAttachment(@PathVariable UUID id,
                                                     @PathVariable UUID attachmentId,
                                                     @AuthenticationPrincipal AuthUser user) {
        var download = requestService.downloadAttachment(id, attachmentId, user);
        auditService.record(
                AuditEventType.ATTACHMENT_DOWNLOADED,
                AuditTargetType.ATTACHMENT,
                attachmentId,
                "requestId=" + id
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

    /** Запрашиваемый новый статус. */
    public record ChangeStatusRequest(@NotNull ReviewStatus status) {
    }

    /** Текст служебного комментария. */
    public record AddCommentRequest(
            @NotBlank
            @Size(max = 2000)
            String body
    ) {
    }

    /** Краткая строка в списке reviewer. */
    public record RequestListItem(
            UUID id,
            String subject,
            String clientName,
            ReviewStatus reviewStatus,
            Instant submittedAt
    ) {
        static RequestListItem from(IntakeRequest request) {
            return new RequestListItem(
                    request.getId(),
                    request.getSubject(),
                    request.getClient().getDisplayName(),
                    request.getReviewStatus(),
                    request.getSubmittedAt()
            );
        }
    }

    /** Поля и состояние заявки для текущей роли. */
    public record RequestResponse(
            UUID id,
            UserRef client,
            String subject,
            String summary,
            String details,
            ReviewStatus reviewStatus,
            Instant submittedAt
    ) {
        static RequestResponse from(IntakeRequest request) {
            return new RequestResponse(
                    request.getId(),
                    new UserRef(
                            request.getClient().getId(),
                            request.getClient().getEmail(),
                            request.getClient().getDisplayName()
                    ),
                    request.getSubject(),
                    request.getSummary(),
                    request.getDetails(),
                    request.getReviewStatus(),
                    request.getSubmittedAt()
            );
        }
    }

    /** Краткая ссылка на учётную запись. */
    public record UserRef(UUID id, String email, String displayName) {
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
