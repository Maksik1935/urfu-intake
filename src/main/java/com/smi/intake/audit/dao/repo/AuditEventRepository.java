package com.smi.intake.audit.dao.repo;

import com.smi.intake.audit.dao.entity.AuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Чтение журнала от новых событий к старым. */
@Repository
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    /** Возвращает последние 500 событий. */
    List<AuditEvent> findTop500ByOrderByOccurredAtDesc();
}
