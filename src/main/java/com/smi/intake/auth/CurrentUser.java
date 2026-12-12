package com.smi.intake.auth;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {

    public ApplicationPrincipal require() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()
            || !(authentication.getPrincipal() instanceof ApplicationPrincipal principal)) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated user is required");
        }

        return principal;
    }
}