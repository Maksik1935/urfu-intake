package com.smi.intake.request.svc;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.constants.UserStatus;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/** Создаёт заявки и управляет назначением reviewer от имени администратора. */
@Service
@RequiredArgsConstructor
public class IntakeRequestService {

    private final IntakeRequestRepository requestRepository;
    private final UserAccountRepository userRepository;
    private final AuditService auditService;
    private final RequestDeletionService requestDeletionService;

    /** Проверяет роли и активность клиента и reviewer, затем создаёт черновик. */
    @Transactional
    public IntakeRequest create(UUID clientId, UUID reviewerId) {
        UserAccount client = requireUser(clientId, UserRole.CLIENT);
        UserAccount reviewer = requireUser(reviewerId, UserRole.REVIEWER);

        IntakeRequest request = requestRepository.save(new IntakeRequest(client, reviewer));

        auditService.record(
                AuditEventType.REQUEST_CREATED,
                AuditTargetType.REQUEST,
                request.getId(),
                "reviewerId=" + reviewerId
        );

        return request;
    }

    /** Назначает reviewer на заявку. */
    @Transactional
    public IntakeRequest assignReviewer(UUID requestId, UUID reviewerId) {
        IntakeRequest request = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        UserAccount reviewer = requireUser(reviewerId, UserRole.REVIEWER);

        request.assignReviewer(reviewer);

        auditService.record(
                AuditEventType.REVIEWER_ASSIGNED,
                AuditTargetType.REQUEST,
                requestId,
                "reviewerId=" + reviewerId
        );

        return request;
    }

    /** Возвращает заявки для админского списка. */
    @Transactional(readOnly = true)
    public List<IntakeRequest> findAll() {
        return requestRepository.findAllByOrderByCreatedAtDesc();
    }

    /** Возвращает заявку по ID для администратора. */
    @Transactional(readOnly = true)
    public IntakeRequest findById(UUID id) {
        return requestRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
    }

    private UserAccount requireUser(UUID id, UserRole role) {
        UserAccount user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        if (user.getRole() != role) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User must have role " + role);
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User is disabled");
        }

        return user;
    }

    /** Блокирует заявку и запускает общее удаление. */
    @Transactional
    public void delete(UUID requestId) {
        requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));

        requestDeletionService.delete(requestId, "admin");
    }
}
