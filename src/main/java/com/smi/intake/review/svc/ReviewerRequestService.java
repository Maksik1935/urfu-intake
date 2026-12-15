package com.smi.intake.review.svc;

import com.smi.intake.attachment.dao.entity.Attachment;
import com.smi.intake.attachment.dao.repo.AttachmentRepository;
import com.smi.intake.attachment.storage.AttachmentStorage;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.request.constants.ReviewStatus;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.review.dao.entity.ReviewComment;
import com.smi.intake.review.dao.repo.ReviewCommentRepository;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Проверяет назначение, ведёт статусы и выдаёт материалы отправленной заявки. */
@Service
@RequiredArgsConstructor
public class ReviewerRequestService {

    private final IntakeRequestRepository requestRepository;
    private final AttachmentRepository attachmentRepository;
    private final ReviewCommentRepository commentRepository;
    private final UserAccountRepository userRepository;
    private final AttachmentStorage storage;
    private final AuditService auditService;

    /** Выбирает отправленные заявки назначенного reviewer. */
    @Transactional(readOnly = true)
    public List<IntakeRequest> findAll(AuthUser user) {
        return requestRepository.findAllForReviewer(user.getUserId());
    }

    /** Возвращает заявку после проверки назначения. */
    @Transactional(readOnly = true)
    public IntakeRequest find(UUID requestId, AuthUser user) {
        return requireRequest(requestId, user);
    }

    /** Проверяет порядок переходов и меняет статус под блокировкой. */
    @Transactional
    public IntakeRequest changeStatus(UUID requestId, AuthUser user, ReviewStatus status) {
        IntakeRequest request = requestRepository.findForReviewerForUpdate(requestId, user.getUserId())
                .orElseThrow(() -> notFound(requestId));

        if (request.getReviewStatus() == status) {
            return request;
        }

        ReviewStatus oldStatus = request.getReviewStatus();

        validateTransition(oldStatus, status);
        request.changeReviewStatus(status);

        auditService.record(
                AuditEventType.REVIEW_STATUS_CHANGED,
                AuditTargetType.REQUEST,
                requestId,
                oldStatus + " -> " + status
        );

        return request;
    }

    /** Сохраняет комментарий и собирает ответ внутри транзакции. */
    @Transactional
    public CommentView addComment(UUID requestId, AuthUser user, String body) {
        IntakeRequest request = requestRepository.findForReviewerForUpdate(requestId, user.getUserId())
                .orElseThrow(() -> notFound(requestId));

        UserAccount author = userRepository.findById(user.getUserId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        ReviewComment comment = commentRepository.save(new ReviewComment(request, author, body.trim()));

        auditService.record(
                AuditEventType.REVIEW_COMMENT_ADDED,
                AuditTargetType.COMMENT,
                comment.getId(),
                "requestId=" + requestId
        );

        return CommentView.from(comment);
    }

    /** Возвращает служебные комментарии в порядке создания. */
    @Transactional(readOnly = true)
    public List<CommentView> findComments(UUID requestId, AuthUser user) {
        requireRequest(requestId, user);
        return commentRepository.findAllByRequest_IdOrderByCreatedAtAsc(requestId).stream()
                .map(CommentView::from)
                .toList();
    }

    /** Возвращает метаданные файлов назначенной заявки. */
    @Transactional(readOnly = true)
    public List<Attachment> findAttachments(UUID requestId, AuthUser user) {
        requireRequest(requestId, user);
        return attachmentRepository.findAllByRequest_IdOrderByCreatedAtAsc(requestId);
    }

    /** Выдаёт файл из назначенной заявки. */
    @Transactional(readOnly = true)
    public AttachmentDownload downloadAttachment(UUID requestId, UUID attachmentId, AuthUser user) {
        requireRequest(requestId, user);

        Attachment attachment = attachmentRepository.findByIdAndRequest_Id(attachmentId, requestId)
                .orElseThrow(() -> auditService.hiddenObject(
                        AuditTargetType.ATTACHMENT, attachmentId, "Attachment not found"
                ));

        return new AttachmentDownload(attachment, storage.load(attachment.getStorageKey()));
    }

    private IntakeRequest requireRequest(UUID requestId, AuthUser user) {
        return requestRepository.findForReviewer(requestId, user.getUserId())
                .orElseThrow(() -> notFound(requestId));
    }

    private void validateTransition(ReviewStatus current, ReviewStatus target) {
        boolean allowed = switch (current) {
            case NOT_STARTED -> target == ReviewStatus.IN_REVIEW;
            case IN_REVIEW -> target == ReviewStatus.COMPLETED;
            case COMPLETED -> false;
        };

        if (!allowed) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid review status transition: " + current + " -> " + target
            );
        }
    }

    private ResponseStatusException notFound(UUID requestId) {
        return auditService.hiddenObject(AuditTargetType.REQUEST, requestId, "Request not found");
    }

    /** Данные комментария с именем автора, загруженным внутри транзакции. */
    public record CommentView(UUID id, UUID authorId, String authorName, String body, Instant createdAt) {
        private static CommentView from(ReviewComment comment) {
            return new CommentView(
                    comment.getId(), comment.getAuthor().getId(), comment.getAuthor().getDisplayName(),
                    comment.getBody(), comment.getCreatedAt()
            );
        }
    }

    /** Метаданные и байты для ответа скачивания. */
    public record AttachmentDownload(Attachment attachment, byte[] content) {
    }
}
