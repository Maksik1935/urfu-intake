package com.smi.intake.request.rest;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.svc.AccessLinkService;
import com.smi.intake.request.constants.ReviewStatus;
import com.smi.intake.request.constants.SubmissionStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.svc.IntakeRequestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Админские операции с заявками, назначениями и ссылками. */
@RestController
@RequestMapping("/api/v1/admin/requests")
@RequiredArgsConstructor
public class AdminRequestController {

    private final IntakeRequestService requestService;
    private final AccessLinkService accessLinkService;
    private final AuditService auditService;

    /** Создаёт пустой черновик для клиента и назначает reviewer. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RequestResponse create(@Valid @RequestBody CreateRequest request) {
        return RequestResponse.from(requestService.create(request.clientId(), request.reviewerId()));
    }

    /** Возвращает список заявок и фиксирует просмотр. */
    @GetMapping
    public List<RequestResponse> findAll() {
        return requestService.findAll().stream()
                .map(RequestResponse::from)
                .toList();
    }

    /** Возвращает карточку заявки и фиксирует просмотр. */
    @GetMapping("/{id}")
    public RequestResponse findById(@PathVariable UUID id) {
        IntakeRequest request = requestService.findById(id);
        auditService.record(AuditEventType.REQUEST_VIEWED, AuditTargetType.REQUEST, id);
        return RequestResponse.from(request);
    }

    /** Назначает reviewer на заявку. */
    @PutMapping("/{id}/reviewer")
    public RequestResponse assignReviewer(@PathVariable UUID id, @Valid @RequestBody AssignReviewer request) {
        return RequestResponse.from(requestService.assignReviewer(id, request.reviewerId()));
    }

    /** Выдаёт токен, срок действия и идентификатор для отзыва. */
    @PostMapping("/{id}/access-links")
    @ResponseStatus(HttpStatus.CREATED)
    public AccessLinkResponse createAccessLink(@PathVariable UUID id) {
        var link = accessLinkService.create(id);
        return new AccessLinkResponse(link.grantId(), link.token(), link.expiresAt());
    }

    /** Удаляет активную ссылку по идентификатору из ответа выдачи. */
    @DeleteMapping("/{id}/access-links/{grantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeAccessLink(@PathVariable UUID id, @PathVariable UUID grantId) {
        accessLinkService.revoke(id, grantId);
    }

    /** Удаляет заявку вместе с материалами. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        requestService.delete(id);
    }

    /** Клиент и reviewer для нового черновика. */
    public record CreateRequest(
            @NotNull UUID clientId,
            @NotNull UUID reviewerId
    ) {
    }

    /** Новый reviewer для существующей заявки. */
    public record AssignReviewer(@NotNull UUID reviewerId) {
    }

    /** Поля и состояние заявки для текущей роли. */
    public record RequestResponse(
            UUID id,
            UserRef client,
            UserRef reviewer,
            String subject,
            String summary,
            String details,
            SubmissionStatus submissionStatus,
            ReviewStatus reviewStatus,
            Instant createdAt,
            Instant updatedAt,
            Instant submittedAt
    ) {
        static RequestResponse from(IntakeRequest request) {
            return new RequestResponse(
                    request.getId(),
                    UserRef.from(request.getClient()),
                    UserRef.from(request.getReviewer()),
                    request.getSubject(),
                    request.getSummary(),
                    request.getDetails(),
                    request.getSubmissionStatus(),
                    request.getReviewStatus(),
                    request.getCreatedAt(),
                    request.getUpdatedAt(),
                    request.getSubmittedAt()
            );
        }
    }

    /** Краткая ссылка на учётную запись. */
    public record UserRef(UUID id, String email, String displayName) {

        static UserRef from(com.smi.intake.user.dao.entity.UserAccount user) {
            return new UserRef(user.getId(), user.getEmail(), user.getDisplayName());
        }
    }

    /** Токен для клиента и идентификатор ссылки для отзыва. */
    public record AccessLinkResponse(UUID grantId, String token, Instant expiresAt) {
    }
}
