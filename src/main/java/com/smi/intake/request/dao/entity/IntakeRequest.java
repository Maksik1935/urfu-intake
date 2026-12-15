package com.smi.intake.request.dao.entity;

import com.smi.intake.request.constants.ReviewStatus;
import com.smi.intake.request.constants.SubmissionStatus;
import com.smi.intake.user.dao.entity.UserAccount;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/** Черновик или отправленная заявка с назначенным reviewer. */
@Entity
@Getter
@Table(name = "intake_request")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IntakeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "client_id")
    private UserAccount client;

    @ManyToOne
    @JoinColumn(name = "reviewer_id")
    private UserAccount reviewer;

    @Column(name = "subject")
    private String subject;

    @Column(name = "summary")
    private String summary;

    @Column(name = "details")
    private String details;

    @Enumerated(EnumType.STRING)
    @Column(name = "submission_status")
    private SubmissionStatus submissionStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status")
    private ReviewStatus reviewStatus;

    @CreationTimestamp
    @Column(name = "created_at")
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    /** Создаёт пустой черновик до начала рассмотрения. */
    public IntakeRequest(UserAccount client, UserAccount reviewer) {
        this.client = client;
        this.reviewer = reviewer;
        this.submissionStatus = SubmissionStatus.DRAFT;
        this.reviewStatus = ReviewStatus.NOT_STARTED;
    }

    /** Назначает reviewer на заявку. */
    public void assignReviewer(UserAccount reviewer) {
        this.reviewer = reviewer;
    }

    /** Сохраняет поля черновика. */
    public void updateDraft(String subject, String summary, String details) {
        this.subject = subject;
        this.summary = summary;
        this.details = details;
    }

    /** Фиксирует отправку заявки. */
    public void submit(Instant submittedAt) {
        this.submissionStatus = SubmissionStatus.SUBMITTED;
        this.submittedAt = submittedAt;
    }

    /** Меняет этап внутреннего рассмотрения. */
    public void changeReviewStatus(ReviewStatus reviewStatus) {
        this.reviewStatus = reviewStatus;
    }
}
