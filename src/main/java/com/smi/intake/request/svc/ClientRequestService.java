package com.smi.intake.request.svc;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.request.constants.SubmissionStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

/** Проверяет область клиентской сессии и закрывает черновик после отправки. */
@Service
@RequiredArgsConstructor
public class ClientRequestService {

    private final IntakeRequestRepository requestRepository;
    private final RequestDeletionService requestDeletionService;
    private final AuditService auditService;

    /** Проверяет владельца и область сессии перед выдачей заявки. */
    @Transactional(readOnly = true)
    public IntakeRequest find(UUID requestId, AuthUser user) {
        checkSessionScope(requestId, user);

        return requestRepository.findForClient(requestId, user.getUserId())
                .orElseThrow(() -> notFound(requestId));
    }

    /** Сохраняет поля черновика. */
    @Transactional
    public IntakeRequest updateDraft(UUID requestId, AuthUser user, String subject, String summary, String details) {
        IntakeRequest request = getDraftForUpdate(requestId, user);
        request.updateDraft(subject, summary, details);

        auditService.record(
                AuditEventType.REQUEST_UPDATED,
                AuditTargetType.REQUEST,
                requestId
        );

        return request;
    }

    /** Проверяет обязательные поля и фиксирует отправку под блокировкой строки. */
    @Transactional
    public IntakeRequest submit(UUID requestId, AuthUser user) {
        IntakeRequest request = getDraftForUpdate(requestId, user);
        validateForSubmit(request);

        request.submit(Instant.now());

        auditService.record(
                AuditEventType.REQUEST_SUBMITTED,
                AuditTargetType.REQUEST,
                requestId
        );

        return request;
    }

    /** Удаляет черновик клиента с вложениями. */
    @Transactional
    public void deleteDraft(UUID requestId, AuthUser user) {
        getDraftForUpdate(requestId, user);
        requestDeletionService.delete(requestId, "client");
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

    private void validateForSubmit(IntakeRequest request) {
        if (isBlank(request.getSubject())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Subject is required");
        }

        if (isBlank(request.getSummary())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Summary is required");
        }

        if (isBlank(request.getDetails())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Details are required");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void checkSessionScope(UUID requestId, AuthUser user) {
        if (!requestId.equals(user.getRequestId())) {
            throw notFound(requestId);
        }
    }

    private ResponseStatusException notFound(UUID requestId) {
        return auditService.hiddenObject(AuditTargetType.REQUEST, requestId, "Request not found");
    }
}
