package com.smi.intake.auth;

import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.constants.UserStatus;
import com.smi.intake.user.dao.entity.UserAccount;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Пользователь в Spring Security. У клиента сессия привязана к одной заявке. */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AuthUser implements UserDetails, CredentialsContainer {

    private final UUID userId;
    private final String username;
    private final String displayName;
    private String password;
    private final UserRole role;
    private final UserStatus status;
    private final UUID requestId;

    /** Создаёт principal для входа внутреннего пользователя по паролю. */
    public static AuthUser from(UserAccount user) {
        return new AuthUser(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getPasswordHash(),
                user.getRole(),
                user.getStatus(),
                null
        );
    }

    /** Создаёт principal со scope одной заявки. */
    public static AuthUser client(UserAccount user, UUID requestId) {
        return new AuthUser(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                null,
                user.getRole(),
                user.getStatus(),
                requestId
        );
    }

    /** Преобразует роль в authority Spring Security. */
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    /** Проверяет статус учётной записи при входе. */
    @Override
    public boolean isEnabled() {
        return status == UserStatus.ACTIVE;
    }

    /** Убирает хеш пароля из объекта пользователя после входа. */
    @Override
    public void eraseCredentials() {
        password = null;
    }
}
