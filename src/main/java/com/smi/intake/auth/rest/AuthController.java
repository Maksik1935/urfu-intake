package com.smi.intake.auth.rest;

import com.smi.intake.auth.AuthUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Выдаёт CSRF-токен и сведения о текущем пользователе. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    /** Возвращает имя заголовка и CSRF-токен. */
    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    /** Возвращает роль и текущую заявку для клиентской сессии. */
    @GetMapping("/me")
    public CurrentUserResponse me(@AuthenticationPrincipal AuthUser user) {
        return new CurrentUserResponse(
                user.getUserId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole().name(),
                user.getRequestId()
        );
    }

    /** Данные для CSRF-заголовка. */
    public record CsrfResponse(String headerName, String token) {
    }

    /** Пользователь и scope клиентской сессии. */
    public record CurrentUserResponse(
            UUID id,
            String email,
            String displayName,
            String role,
            UUID requestId
    ) {
    }
}
