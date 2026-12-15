package com.smi.intake;

import com.smi.intake.audit.constants.AuditEventType;
import com.smi.intake.audit.constants.AuditTargetType;
import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.auth.AuthUser;
import com.smi.intake.config.SecurityConfig;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.rest.AdminUserController;
import com.smi.intake.user.svc.UserAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(ApiSecurityTest.Config.class)
class ApiSecurityTest {

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, AdminUserController.class})
    static class Config {
    }

    private static final String USERS = "/api/v1/admin/users";
    private static final String NEW_CLIENT = """
            {"email":"client@test.local","displayName":"Client","role":"CLIENT"}
            """;

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private AuditService audit;

    @MockitoBean
    private UserAccountService accounts;

    private MockMvc mvc;

    @BeforeEach
    void configureMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void anonymousAccessRequiresAuthenticationAndIsAudited() throws Exception {
        mvc.perform(get(USERS)).andExpect(status().isUnauthorized());
        verify(audit).record(AuditEventType.ACCESS_DENIED, AuditTargetType.SECURITY, null);
        verifyNoInteractions(accounts);
    }

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"CLIENT", "REVIEWER"})
    void nonAdminCannotListAccounts(UserRole role) throws Exception {
        mvc.perform(get(USERS).with(user(principal(role))))
                .andExpect(status().isForbidden());

        verify(audit).record(AuditEventType.ACCESS_DENIED, AuditTargetType.SECURITY, null);
        verifyNoInteractions(accounts);
    }

    @Test
    void writeRequiresCsrfEvenForAdmin() throws Exception {
        mvc.perform(post(USERS).with(user(principal(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_CLIENT))
                .andExpect(status().isForbidden());
        verify(audit).record(AuditEventType.ACCESS_DENIED, AuditTargetType.SECURITY, null);
        verifyNoInteractions(accounts);
    }

    @Test
    void adminCanCreateAccountWithoutReturningPasswordHash() throws Exception {
        when(accounts.create("client@test.local", "Client", UserRole.CLIENT, null))
                .thenReturn(new UserAccount("client@test.local", "Client", "stored-hash", UserRole.CLIENT));

        mvc.perform(post(USERS).with(user(principal(UserRole.ADMIN))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_CLIENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CLIENT"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotHaveJsonPath());
    }

    private AuthUser principal(UserRole role) {
        var account = new UserAccount(role.name().toLowerCase() + "@test.local", role.name(), null, role);
        account.setId(UUID.randomUUID());
        return role == UserRole.CLIENT ? AuthUser.client(account, UUID.randomUUID()) : AuthUser.from(account);
    }
}
