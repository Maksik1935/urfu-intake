package com.smi.intake.request.svc;

import com.smi.intake.attachment.dao.entity.Attachment;
import com.smi.intake.attachment.dao.repo.AttachmentRepository;
import com.smi.intake.attachment.storage.AttachmentDeletionQueue;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.dao.repo.AccessGrantRepository;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.review.dao.repo.ReviewCommentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Удаляет заявку и связанные записи. Файлы ставит в очередь удаления. */
@Service
@RequiredArgsConstructor
public class RequestDeletionService {

    private final IntakeRequestRepository requestRepository;
    private final AttachmentRepository attachmentRepository;
    private final ReviewCommentRepository commentRepository;
    private final AccessGrantRepository grantRepository;
    private final AttachmentDeletionQueue deletionQueue;
    private final AuditService auditService;

    /** Удаляет метаданные, ставит файлы в очередь и фиксирует причину. */
    @Transactional
    public void delete(UUID requestId, String reason) {
        List<Attachment> attachments = attachmentRepository.findAllByRequest_IdOrderByCreatedAtAsc(requestId);

        attachments.forEach(attachment -> deletionQueue.enqueue(attachment.getStorageKey()));

        // Удаляем загруженные вложения через JPA, чтобы Hibernate учёл их при удалении заявки.
        attachmentRepository.deleteAll(attachments);

        commentRepository.deleteAllByRequestId(requestId);
        grantRepository.deleteAllByRequestId(requestId);
        requestRepository.deleteById(requestId);

        auditService.record(
                AuditEventType.REQUEST_DELETED,
                AuditTargetType.REQUEST,
                requestId,
                "reason=" + reason
        );
    }
}
