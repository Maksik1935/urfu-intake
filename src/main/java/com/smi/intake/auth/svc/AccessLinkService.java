package com.smi.intake.auth.svc;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.auth.dao.entity.AccessGrant;
import com.smi.intake.auth.dao.repo.AccessGrantRepository;
import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.constants.UserStatus;
import com.smi.intake.user.dao.entity.UserAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/** Выдаёт, погашает и отзывает одноразовые ссылки на заявку. */
@Service
@RequiredArgsConstructor
public class AccessLinkService {

    private static final Duration LINK_TTL = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccessGrantRepository grantRepository;
    private final IntakeRequestRepository requestRepository;
    private final AuditService auditService;

    /** Генерирует токен на 15 минут и сохраняет только его SHA-256. */
    @Transactional
    public CreatedAccessLink create(UUID requestId) {
        IntakeRequest request = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));

        if (request.getClient().getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Client is disabled");
        }

        String token = generateToken();
        Instant expiresAt = Instant.now().plus(LINK_TTL);

        AccessGrant grant = grantRepository.save(
                new AccessGrant(request, hash(token), expiresAt)
        );

        auditService.record(
                AuditEventType.ACCESS_LINK_ISSUED,
                AuditTargetType.ACCESS_GRANT,
                grant.getId(),
                "requestId=" + requestId
        );

        return new CreatedAccessLink(grant.getId(), token, expiresAt);
    }

    /** Отзывает незавершённый вход. Выданная ранее сессия живёт до своего таймаута. */
    @Transactional
    public void revoke(UUID requestId, UUID grantId) {
        if (grantRepository.revoke(requestId, grantId) != 1) {
            throw auditService.hiddenObject(AuditTargetType.ACCESS_GRANT, grantId, "Active access link not found");
        }

        auditService.record(
                AuditEventType.ACCESS_LINK_REVOKED, AuditTargetType.ACCESS_GRANT, grantId,
                "requestId=" + requestId
        );
    }

    /** Погашает действующий одноразовый токен. */
    @Transactional
    public AuthUser consume(String token) {
        String tokenHash = hash(token.trim());

        // Погашение и отзыв меняют одну строку. Из двух операций пройдёт только одна.
        if (grantRepository.consume(tokenHash) != 1) {
            throw rejected();
        }

        AccessGrant grant = grantRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new IllegalStateException("Consumed access grant not found"));

        UserAccount client = grant.getRequest().getClient();

        if (client.getStatus() != UserStatus.ACTIVE) {
            throw rejected();
        }

        auditService.recordAs(
                client.getId(),
                UserRole.CLIENT,
                AuditEventType.ACCESS_LINK_CONSUMED,
                AuditTargetType.ACCESS_GRANT,
                grant.getId(),
                "requestId=" + grant.getRequest().getId()
        );

        return AuthUser.client(client, grant.getRequest().getId());
    }

    private ResponseStatusException rejected() {
        auditService.recordIndependent(
                AuditEventType.ACCESS_LINK_REJECTED, AuditTargetType.SECURITY, null, null
        );
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired access link");
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Результат выдачи. Открытый токен возвращается только здесь. */
    public record CreatedAccessLink(UUID grantId, String token, Instant expiresAt) {
    }
}
