package com.smi.intake.config;

import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.dao.repo.UserAccountRepository;
import com.smi.intake.user.svc.UserAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Создаёт демо-администратора в dev при заданном пароле. */
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DevDataInitializer implements ApplicationRunner {

    private final UserAccountRepository userRepository;
    private final UserAccountService userService;

    @Value("${app.bootstrap.admin-password:}")
    private String adminPassword;

    /** Создаёт тестового администратора при заданном пароле. */
    @Override
    public void run(ApplicationArguments args) {
        if (!adminPassword.isBlank() && !userRepository.existsByEmailIgnoreCase("admin@test.local")) {
            userService.create("admin@test.local", "Test Admin", UserRole.ADMIN, adminPassword);
        }
    }
}
