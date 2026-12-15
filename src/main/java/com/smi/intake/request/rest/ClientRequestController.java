package com.smi.intake.request.rest;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.request.constants.ReviewStatus;
import com.smi.intake.request.constants.SubmissionStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.svc.ClientRequestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

/** Просмотр своей заявки и работа с черновиком. */
@RestController
@RequestMapping("/api/v1/client/requests")
@RequiredArgsConstructor
public class ClientRequestController {

    private final ClientRequestService requestService;
    private final AuditService auditService;

    /** Возвращает карточку заявки и фиксирует просмотр. */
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

    /** Сохраняет текущий набор полей черновика. */
    @PutMapping("/{id}")
    public RequestResponse update(@PathVariable UUID id,
                                  @AuthenticationPrincipal AuthUser user,
                                  @Valid @RequestBody UpdateDraftRequest body) {

        return RequestResponse.from(requestService.updateDraft(id, user, body.subject(), body.summary(), body.details()));
    }

    /** Подтверждает отправку заявки отдельным действием. */
    @PostMapping("/{id}/submit")
    public RequestResponse submit(@PathVariable UUID id, @AuthenticationPrincipal AuthUser user) {
        return RequestResponse.from(requestService.submit(id, user));
    }

    /** Удаляет черновик и его материалы. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal AuthUser user) {
        requestService.deleteDraft(id, user);
    }

    /** Поля черновика. Обязательность проверяется при отправке. */
    public record UpdateDraftRequest(
            @Size(max = 120) String subject,
            @Size(max = 500) String summary,
            @Size(max = 5000) String details
    ) {
    }

    /** Поля и состояние заявки для текущей роли. */
    public record RequestResponse(
            UUID id,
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
}
