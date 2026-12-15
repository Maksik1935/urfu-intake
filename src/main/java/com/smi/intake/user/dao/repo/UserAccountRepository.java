package com.smi.intake.user.dao.repo;

import com.smi.intake.user.dao.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Поиск учётных записей по email без учёта регистра. */
@Repository
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    /** Ищет учётную запись по email без учёта регистра. */
    Optional<UserAccount> findByEmailIgnoreCase(String email);

    /** Проверяет, занят ли email. */
    boolean existsByEmailIgnoreCase(String email);
}
