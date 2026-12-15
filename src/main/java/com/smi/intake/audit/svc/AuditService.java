package com.smi.intake.audit.svc;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.dao.entity.AuditEvent;
import com.smi.intake.audit.dao.repo.AuditEventRepository;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.user.constants.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** Пишет события с текущим или явно указанным участником. */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEventRepository auditRepository;

    /** Пишет событие от участника из контекста безопасности. */
    public void record(AuditEventType eventType, AuditTargetType targetType, UUID targetId) {
        record(eventType, targetType, targetId, null);
    }

    /** Пишет событие от участника из контекста безопасности. */
    public void record(AuditEventType eventType, AuditTargetType targetType, UUID targetId, String details) {
        AuthUser actor = currentUser();

        auditRepository.save(new AuditEvent(
                actor != null ? actor.getUserId() : null,
                actor != null ? actor.getRole() : null,
                eventType,
                targetType,
                targetId,
                details
        ));
    }

    /** Пишет событие от явно указанного участника. */
    public void recordAs(UUID actorUserId, UserRole actorRole, AuditEventType eventType,
                         AuditTargetType targetType, UUID targetId, String details) {
        auditRepository.save(new AuditEvent(
                actorUserId,
                actorRole,
                eventType,
                targetType,
                targetId,
                details
        ));
    }

    /** Пишет отказ в отдельной транзакции, даже если операция откатится. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependent(AuditEventType eventType, AuditTargetType targetType,
                                  UUID targetId, String details) {
        record(eventType, targetType, targetId, details);
    }

    /** Пишет отказ в аудит и возвращает одинаковый 404 для скрытого и отсутствующего объекта. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ResponseStatusException hiddenObject(AuditTargetType targetType, UUID targetId, String message) {
        // Один и тот же 404 для чужого и отсутствующего объекта. Аудит переживает откат запроса.
        record(AuditEventType.ACCESS_DENIED, targetType, targetId, "not-visible");
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    private AuthUser currentUser() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()
            || !(authentication.getPrincipal() instanceof AuthUser user)) {
            return null;
        }

        return user;
    }
}
