package com.smi.intake.user.dao.entity;

import com.smi.intake.user.constants.UserRole;
import com.smi.intake.user.constants.UserStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.Objects;
import java.util.UUID;

@Entity
@Getter @Setter
@Table(name = "user_account")
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "email")
    private String email;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "password_hash")
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private UserStatus status;

    protected UserAccount() {
    }

    public UserAccount(String email, String displayName, String passwordHash, UserRole role) {
        this.email = Objects.requireNonNull(email);
        this.displayName = Objects.requireNonNull(displayName);
        this.passwordHash = passwordHash;
        this.role = Objects.requireNonNull(role);
        this.status = UserStatus.ACTIVE;
    }
}