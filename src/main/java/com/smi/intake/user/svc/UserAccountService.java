package com.smi.intake.user.svc;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.constants.UserStatus;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Создаёт учётные записи, хеширует пароли и меняет статус. */
@Service
@RequiredArgsConstructor
public class UserAccountService {

    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserAccountRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    /** Нормализует email и хеширует пароль внутренних пользователей. */
    @Transactional
    public UserAccount create(String email, String displayName, UserRole role, String password) {
        email = email.trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User with this email already exists");
        }

        String passwordHash = switch (role) {
            case CLIENT -> null;
            case REVIEWER, ADMIN -> passwordEncoder.encode(requirePassword(password));
        };

        UserAccount user = userRepository.save(
                new UserAccount(email, displayName.trim(), passwordHash, role)
        );

        auditService.record(
                AuditEventType.USER_CREATED,
                AuditTargetType.USER,
                user.getId(),
                "role=" + role
        );

        return user;
    }

    /** Возвращает все учётные записи. */
    @Transactional(readOnly = true)
    public List<UserAccount> findAll() {
        return userRepository.findAll();
    }

    /** Возвращает учётную запись по ID. */
    @Transactional(readOnly = true)
    public UserAccount findById(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private String requirePassword(String password) {
        if (password == null || password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is required for internal users");
        }

        if (password.codePointCount(0, password.length()) < MIN_PASSWORD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 12 characters");
        }

        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must fit in 72 UTF-8 bytes");
        }

        return password;
    }

    /** Меняет статус для последующих входов и пишет аудит. */
    @Transactional
    public UserAccount changeStatus(UUID id, UserStatus status) {
        UserAccount user = findById(id);

        if (user.getStatus() == status) {
            return user;
        }

        UserStatus oldStatus = user.getStatus();
        user.setStatus(status);

        auditService.record(
                AuditEventType.USER_STATUS_CHANGED,
                AuditTargetType.USER,
                id,
                oldStatus + " -> " + status
        );

        return user;
    }
}
