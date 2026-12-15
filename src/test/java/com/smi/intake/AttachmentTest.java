package com.smi.intake;

import com.smi.intake.attachment.dao.entity.Attachment;
import com.smi.intake.attachment.dao.repo.AttachmentRepository;
import com.smi.intake.attachment.scanner.DemoMalwareScanner;
import com.smi.intake.attachment.storage.AttachmentDeletionQueue;
import com.smi.intake.attachment.storage.LocalAttachmentStorage;
import com.smi.intake.attachment.svc.AttachmentService;
import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.entity.UserAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AttachmentTest {

    private static final byte[] PDF_HEADER = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG_HEADER = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
    private static final byte[] JPEG_HEADER = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};

    @TempDir
    Path directory;

    private final UUID requestId = UUID.randomUUID();
    private final UserAccount client = new UserAccount("client@test.local", "Client", null, UserRole.CLIENT);
    private final AuthUser user = AuthUser.client(client, requestId);
    private final AttachmentRepository attachments = mock(AttachmentRepository.class);
    private final IntakeRequestRepository requests = mock(IntakeRequestRepository.class);
    private final AttachmentDeletionQueue deletionQueue = mock(AttachmentDeletionQueue.class);
    private final AuditService audit = mock(AuditService.class);
    private AttachmentService service;

    @BeforeEach
    void prepare() {
        when(requests.findForClientForUpdate(requestId, client.getId()))
                .thenReturn(Optional.of(new IntakeRequest(client, null)));
        service = new AttachmentService(attachments, requests, new LocalAttachmentStorage(directory.toString()),
                deletionQueue, new DemoMalwareScanner(), audit);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    static Stream<Arguments> validTypes() {
        return Stream.of(
                Arguments.of("document.pdf", "application/pdf", PDF_HEADER),
                Arguments.of("photo.JPEG", "image/jpeg", JPEG_HEADER),
                Arguments.of("diagram.png", "image/png", PNG_HEADER)
        );
    }

    @ParameterizedTest(name = "{0} ({1})")
    @MethodSource("validTypes")
    void acceptsAllowedTypesAndStoresUnderAnInternalKey(String filename, String type, byte[] bytes) throws IOException {
        when(attachments.save(any())).thenAnswer(call -> call.getArgument(0));
        Attachment attachment = service.upload(requestId, user, file(filename, type, bytes));

        assertEquals(filename, attachment.getOriginalFilename());
        assertEquals(type, attachment.getFileType().getMediaType());
        assertEquals(64, attachment.getSha256().length());
        assertArrayEquals(bytes, Files.readAllBytes(directory.resolve(attachment.getStorageKey())));
        assertFalse(Files.exists(directory.resolve(filename)));
    }

    static Stream<Arguments> rejectedFiles() {
        return Stream.of(
                Arguments.of("document.exe.pdf", "application/pdf", PDF_HEADER, 400),
                Arguments.of("document.pdf", "image/png", PDF_HEADER, 415),
                Arguments.of("diagram.png", "image/png", PDF_HEADER, 415),
                Arguments.of("document.pdf", "application/pdf", new byte[]{1, 2, 3}, 415),
                Arguments.of("document.pdf", "application/pdf", new byte[0], 400),
                Arguments.of("document.pdf", "application/pdf", new byte[5 * 1024 * 1024 + 1], 413),
                Arguments.of("scanner.pdf", "application/pdf",
                        "%PDF-1.7 EICAR-STANDARD-ANTIVIRUS-TEST-FILE".getBytes(StandardCharsets.US_ASCII), 422)
        );
    }

    @ParameterizedTest(name = "{0} ({1}) → {3}")
    @MethodSource("rejectedFiles")
    void rejectsFileBeforeWritingMetadataOrBytes(String filename, String type, byte[] bytes, int status) throws IOException {
        assertStatus(status, () -> service.upload(requestId, user, file(filename, type, bytes)));
        verify(attachments, never()).save(any());
        assertStorageEmpty();
    }

    @Test
    void rejectsSixthAttachment() throws IOException {
        when(attachments.countByRequest_Id(requestId)).thenReturn(5L);
        assertStatus(409, () -> service.upload(requestId, user, file("sixth.pdf", "application/pdf", PDF_HEADER)));
        verify(attachments, never()).save(any());
        assertStorageEmpty();
    }

    @Test
    void removesBytesWhenAuditFailureRollsBackUpload() throws IOException {
        when(attachments.save(any())).thenAnswer(call -> call.getArgument(0));
        doThrow(new IllegalStateException("Audit unavailable")).when(audit).record(
                eq(AuditEventType.ATTACHMENT_UPLOADED), eq(AuditTargetType.ATTACHMENT), nullable(UUID.class), anyString());

        assertThrows(IllegalStateException.class,
                () -> service.upload(requestId, user, file("document.pdf", "application/pdf", PDF_HEADER)));

        TransactionSynchronizationUtils.invokeAfterCompletion(
                TransactionSynchronizationManager.getSynchronizations(), TransactionSynchronization.STATUS_ROLLED_BACK);
        assertStorageEmpty();
    }

    private MockMultipartFile file(String name, String contentType, byte[] bytes) {
        return new MockMultipartFile("file", name, contentType, bytes);
    }

    private void assertStorageEmpty() throws IOException {
        try (var paths = Files.list(directory)) {
            assertEquals(0, paths.count());
        }
    }

    private static void assertStatus(int expected, Runnable action) {
        assertEquals(expected, assertThrows(ResponseStatusException.class, action::run).getStatusCode().value());
    }
}
