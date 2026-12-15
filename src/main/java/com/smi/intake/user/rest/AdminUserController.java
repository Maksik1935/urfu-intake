package com.smi.intake.user.rest;

import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.constants.UserStatus;
import com.smi.intake.user.dao.entity.UserAccount;
import com.smi.intake.user.svc.UserAccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Создание, просмотр и блокировка учётных записей администратором. */
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserAccountService userService;

    /** Создаёт тестовую учётную запись с выбранной ролью. */
    @PostMapping
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return UserResponse.from(userService.create(
                request.email(),
                request.displayName(),
                request.role(),
                request.password()
        ));
    }

    /** Возвращает список учётных записей. */
    @GetMapping
    public List<UserResponse> findAll() {
        return userService.findAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    /** Возвращает учётную запись по ID. */
    @GetMapping("/{id}")
    public UserResponse findById(@PathVariable UUID id) {
        return UserResponse.from(userService.findById(id));
    }

    /** Меняет статус входа для этой учётной записи. */
    @PutMapping("/{id}/status")
    public UserResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeStatusRequest request) {
        return UserResponse.from(userService.changeStatus(id, request.status()));
    }

    /** Данные новой учётной записи. Пароль применяется для внутренних ролей. */
    public record CreateUserRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 255) String displayName,
            @NotNull UserRole role,
            String password
    ) {
    }

    /** Поля учётной записи, доступные администратору. */
    public record UserResponse(
            UUID id,
            String email,
            String displayName,
            UserRole role,
            UserStatus status
    ) {
        static UserResponse from(UserAccount user) {
            return new UserResponse(
                    user.getId(),
                    user.getEmail(),
                    user.getDisplayName(),
                    user.getRole(),
                    user.getStatus()
            );
        }
    }

    /** Запрашиваемый статус учётной записи. */
    public record ChangeStatusRequest(@NotNull UserStatus status) {
    }
}
