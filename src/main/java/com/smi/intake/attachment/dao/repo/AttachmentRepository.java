package com.smi.intake.attachment.dao.repo;

import com.smi.intake.attachment.dao.entity.Attachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Поиск и подсчёт вложений заявки. */
@Repository
public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {

    /** Возвращает записи заявки от старых к новым. */
    List<Attachment> findAllByRequest_IdOrderByCreatedAtAsc(UUID requestId);

    /** Ищет вложение только в указанной заявке. */
    Optional<Attachment> findByIdAndRequest_Id(UUID id, UUID requestId);

    /** Считает вложения заявки. */
    long countByRequest_Id(UUID requestId);
}
