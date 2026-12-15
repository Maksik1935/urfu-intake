package com.smi.intake.review.dao.entity;

import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.user.dao.entity.UserAccount;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/** Служебный комментарий reviewer к заявке. */
@Entity
@Getter
@Table(name = "review_comment")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewComment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "request_id")
    private IntakeRequest request;

    @ManyToOne
    @JoinColumn(name = "author_id")
    private UserAccount author;

    @Column(name = "body")
    private String body;

    @CreationTimestamp
    @Column(name = "created_at")
    private Instant createdAt;

    /** Привязывает комментарий к заявке и автору. */
    public ReviewComment(IntakeRequest request, UserAccount author, String body) {
        this.request = request;
        this.author = author;
        this.body = body;
    }
}
