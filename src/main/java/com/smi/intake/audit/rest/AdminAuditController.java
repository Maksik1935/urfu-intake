package com.smi.intake.audit.rest;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.dao.entity.AuditEvent;
import com.smi.intake.audit.dao.repo.AuditEventRepository;
import com.smi.intake.user.constants.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Последние 500 событий аудита для администратора. */
@RestController
@RequestMapping("/api/v1/admin/audit-events")
@RequiredArgsConstructor
public class AdminAuditController {

    private final AuditEventRepository auditRepository;

    /** Возвращает последние 500 записей аудита. */
    @GetMapping
    public List<AuditEventResponse> findAll() {
        return auditRepository.findTop500ByOrderByOccurredAtDesc().stream()
                .map(AuditEventResponse::from)
                .toList();
    }

    /** Событие аудита в API администратора. */
    public record AuditEventResponse(
            UUID id,
            Instant occurredAt,
            UUID actorUserId,
            UserRole actorRole,
            AuditEventType eventType,
            AuditTargetType targetType,
            UUID targetId,
            String details
    ) {
        static AuditEventResponse from(AuditEvent event) {
            return new AuditEventResponse(
                    event.getId(),
                    event.getOccurredAt(),
                    event.getActorUserId(),
                    event.getActorRole(),
                    event.getEventType(),
                    event.getTargetType(),
                    event.getTargetId(),
                    event.getDetails()
            );
        }
    }
}
