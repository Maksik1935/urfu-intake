package com.smi.intake.attachment.dao.entity;

import com.smi.intake.attachment.constants.AttachmentType;
import com.smi.intake.request.dao.entity.IntakeRequest;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/** Метаданные файла. Содержимое хранится отдельно под случайным ключом. */
@Entity
@Getter
@Table(name = "attachment")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attachment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "request_id")
    private IntakeRequest request;

    @Column(name = "original_filename")
    private String originalFilename;

    @Column(name = "storage_key")
    private String storageKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_type")
    private AttachmentType fileType;

    @Column(name = "size_bytes")
    private long sizeBytes;

    @Column(name = "sha256")
    private String sha256;

    @CreationTimestamp
    @Column(name = "created_at")
    private Instant createdAt;

    /** Создаёт метаданные проверенного файла. */
    public Attachment(IntakeRequest request, String originalFilename, String storageKey,
                      AttachmentType fileType, long sizeBytes, String sha256) {
        this.request = request;
        this.originalFilename = originalFilename;
        this.storageKey = storageKey;
        this.fileType = fileType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
    }
}
