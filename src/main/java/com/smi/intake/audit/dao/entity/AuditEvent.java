package com.smi.intake.audit.dao.entity;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.user.constants.UserRole;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/** Запись аудита. Идентификаторы сохраняются и после удаления объектов. */
@Entity
@Getter
@Table(name = "audit_event")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @CreationTimestamp
    @Column(name = "occurred_at")
    private Instant occurredAt;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role")
    private UserRole actorRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type")
    private AuditEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type")
    private AuditTargetType targetType;

    @Column(name = "target_id")
    private UUID targetId;

    @Column(name = "details")
    private String details;

    /** Создаёт запись журнала с участником и объектом. */
    public AuditEvent(UUID actorUserId, UserRole actorRole, AuditEventType eventType,
                      AuditTargetType targetType, UUID targetId, String details) {
        this.actorUserId = actorUserId;
        this.actorRole = actorRole;
        this.eventType = eventType;
        this.targetType = targetType;
        this.targetId = targetId;
        this.details = details;
    }
}
