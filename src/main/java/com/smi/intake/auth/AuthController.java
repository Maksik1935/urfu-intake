package com.smi.intake.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final SecuritySessionService securitySessionService;

    public AuthController(AuthenticationManager authenticationManager,
                          SecuritySessionService securitySessionService) {
        this.authenticationManager = authenticationManager;
        this.securitySessionService = securitySessionService;
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getParameterName(), token.getToken());
    }

    @PostMapping("/login")
    public CurrentUserResponse login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest httpRequest,
                                     HttpServletResponse httpResponse) {

        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.email().trim(), request.password())
        );

        securitySessionService.establish(authentication, httpRequest, httpResponse);

        ApplicationPrincipal principal = (ApplicationPrincipal) authentication.getPrincipal();
        return CurrentUserResponse.from(principal);
    }

    @GetMapping("/me")
    public CurrentUserResponse current(Authentication authentication) {
        return CurrentUserResponse.from((ApplicationPrincipal) authentication.getPrincipal());
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record CsrfResponse(
            String headerName,
            String parameterName,
            String token
    ) {
    }

    public record CurrentUserResponse(
            UUID id,
            String email,
            String displayName,
            String role
    ) {
        static CurrentUserResponse from(ApplicationPrincipal principal) {
            return new CurrentUserResponse(
                    principal.userId(),
                    principal.email(),
                    principal.displayName(),
                    principal.role().name()
            );
        }
    }
}