package com.smi.intake.user.dao.repo;

import com.smi.intake.user.dao.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    @Query(value = """
        select *
        from user_account
        where lower(email) = lower(:email)
        """, nativeQuery = true)
    Optional<UserAccount> findByEmailIgnoreCase(@Param("email") String email);
}