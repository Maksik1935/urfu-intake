package com.smi.intake.auth.dao.entity;

import com.smi.intake.request.dao.entity.IntakeRequest;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/** Хеш одноразового токена, его срок и отметка погашения. */
@Entity
@Getter
@Table(name = "access_grant")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccessGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "request_id")
    private IntakeRequest request;

    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @CreationTimestamp
    @Column(name = "created_at")
    private Instant createdAt;

    /** Создаёт непогашенное разрешение из хеша токена. */
    public AccessGrant(IntakeRequest request, String tokenHash, Instant expiresAt) {
        this.request = request;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }
}
