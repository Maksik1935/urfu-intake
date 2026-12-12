package com.smi.intake.auth;

import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class PasswordUserDetailsService implements UserDetailsService {

    private final UserAccountRepository userRepository;

    public PasswordUserDetailsService(UserAccountRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        UserAccount user = userRepository.findByEmailIgnoreCase(username.trim())
                .filter(this::canUsePasswordAuthentication)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        return PasswordUserPrincipal.from(user);
    }

    private boolean canUsePasswordAuthentication(UserAccount user) {
        return user.getRole() != UserRole.CLIENT && user.getPasswordHash() != null;
    }
}