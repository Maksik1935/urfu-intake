package com.smi.intake.auth.rest;

import com.smi.intake.auth.AuthUser;
import com.smi.intake.auth.svc.AccessLinkService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

/** Обменивает одноразовый токен на клиентскую HTTP-сессию. */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AccessLinkController {

    private final AccessLinkService accessLinkService;
    private final SecurityContextRepository securityContextRepository;

    /** Погашает токен, меняет ID сессии и сохраняет клиентский контекст. */
    @PostMapping("/access-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void consume(@Valid @RequestBody AccessLinkRequest request,
                        HttpServletRequest httpRequest,
                        HttpServletResponse httpResponse) {

        AuthUser user = accessLinkService.consume(request.token());

        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                user, null, user.getAuthorities()
        );

        if (httpRequest.getSession(false) == null) {
            httpRequest.getSession(true);
        } else {
            httpRequest.changeSessionId();
        }

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        securityContextRepository.saveContext(context, httpRequest, httpResponse);
    }

    /** Одноразовый токен из ссылки клиента. */
    public record AccessLinkRequest(@NotBlank String token) {
    }
}
