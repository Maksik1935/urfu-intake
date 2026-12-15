package com.smi.intake.config;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.user.constants.UserRole;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/** Правила доступа к API, сессии, CSRF и вход по паролю. */
@Configuration
public class SecurityConfig {

    // data: нужен только для пустого favicon в HTML.
    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
            + "object-src 'none'; base-uri 'none'; frame-src 'none'; frame-ancestors 'none'; form-action 'self'";

    /** Возвращает стандартный делегирующий PasswordEncoder. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Настраивает границы ролей, обработку отказов и вход. */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository securityContextRepository,
                                                   AuditService auditService) throws Exception {
        http
                .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_SECURITY_POLICY)))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/styles.css", "/app.js", "/ready").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/access-link").permitAll()
                        .requestMatchers("/api/v1/client/**").hasRole(UserRole.CLIENT.name())
                        .requestMatchers("/api/v1/reviewer/**").hasRole(UserRole.REVIEWER.name())
                        .requestMatchers("/api/v1/admin/**").hasRole(UserRole.ADMIN.name())
                        .requestMatchers("/api/v1/auth/me", "/api/v1/auth/logout").authenticated()
                        .anyRequest().denyAll()
                )
                .formLogin(form -> form
                        .loginProcessingUrl("/api/v1/auth/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler((request, response, authentication) -> {
                            AuthUser user = (AuthUser) authentication.getPrincipal();
                            auditService.recordAs(user.getUserId(), user.getRole(),
                                    AuditEventType.LOGIN_SUCCESS, AuditTargetType.SECURITY, null, null);
                            response.setStatus(HttpStatus.NO_CONTENT.value());
                        })
                        .failureHandler((request, response, exception) -> {
                            auditService.record(AuditEventType.AUTHENTICATION_FAILED, AuditTargetType.SECURITY, null);
                            response.sendError(HttpStatus.UNAUTHORIZED.value(), "Invalid credentials");
                        })
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/api/v1/auth/logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpStatus.NO_CONTENT.value()))
                )
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> {
                            auditService.record(AuditEventType.ACCESS_DENIED, AuditTargetType.SECURITY, null);
                            response.sendError(HttpStatus.UNAUTHORIZED.value());
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            auditService.record(AuditEventType.ACCESS_DENIED, AuditTargetType.SECURITY, null);
                            response.sendError(HttpStatus.FORBIDDEN.value());
                        })
                )
                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                );

        return http.build();
    }

    /** Хранит контекст Spring Security в HTTP-сессии. */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }
}
