package com.smi.intake;

import com.smi.intake.audit.svc.AuditService;
import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import com.smi.intake.user.svc.UserAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserAccountTest {

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private final UserAccountService service = new UserAccountService(users, encoder, mock(AuditService.class));

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"REVIEWER", "ADMIN"})
    void requiresTwelveCharactersForInternalAccounts(UserRole role) {
        var failure = assertThrows(ResponseStatusException.class,
                () -> service.create("internal@test.local", "Internal", role, "🚀".repeat(11)));
        assertEquals(400, failure.getStatusCode().value());
        verify(users, never()).save(any());

        when(users.save(any())).thenAnswer(call -> call.getArgument(0));
        String password = "a".repeat(12);
        var account = service.create("internal@test.local", "Internal", role, password);
        assertTrue(encoder.matches(password, account.getPasswordHash()));
    }

    @Test
    void enforcesBcryptLimitInUtf8Bytes() {
        var failure = assertThrows(ResponseStatusException.class,
                () -> service.create("reviewer@test.local", "Reviewer", UserRole.REVIEWER, "я".repeat(37)));
        assertEquals(400, failure.getStatusCode().value());
        verify(users, never()).save(any());

        when(users.save(any())).thenAnswer(call -> call.getArgument(0));
        String password = "я".repeat(36);
        var account = service.create(" REVIEWER@test.local ", "Reviewer", UserRole.REVIEWER, password);
        assertEquals("reviewer@test.local", account.getEmail());
        assertNotEquals(password, account.getPasswordHash());
        assertTrue(encoder.matches(password, account.getPasswordHash()));
    }

    @Test
    void clientAccountHasNoPasswordHash() {
        when(users.save(any())).thenAnswer(call -> call.getArgument(0));
        assertNull(service.create("client@test.local", "Client", UserRole.CLIENT, "synthetic").getPasswordHash());
    }

}
