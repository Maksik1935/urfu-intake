package com.smi.intake.auth;

import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Загружает администратора или reviewer для входа по паролю. */
@Service
@RequiredArgsConstructor
public class PasswordUserDetailsService implements UserDetailsService {

    private final UserAccountRepository userRepository;

    /** Находит пользователя с паролем по email. */
    @Override
    public UserDetails loadUserByUsername(String username) {
        UserAccount user = userRepository.findByEmailIgnoreCase(username.trim())
                .filter(u -> u.getRole() != UserRole.CLIENT)
                .filter(u -> u.getPasswordHash() != null)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        return AuthUser.from(user);
    }
}
