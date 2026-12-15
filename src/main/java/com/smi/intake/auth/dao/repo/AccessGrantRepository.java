package com.smi.intake.auth.dao.repo;

import com.smi.intake.auth.dao.entity.AccessGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Погашение и отзыв одноразовых ссылок через изменение строки в БД. */
@Repository
public interface AccessGrantRepository extends JpaRepository<AccessGrant, UUID> {

    /** Ищет разрешение по хешу токена. */
    Optional<AccessGrant> findByTokenHash(String tokenHash);

    /** Атомарно обновляет непогашенную строку. Возвращает число обновлённых строк. */
    @Modifying
    @Query(value = """
        update access_grant
        set consumed_at = current_timestamp
        where token_hash = :tokenHash
          and consumed_at is null
          and expires_at > current_timestamp
        """, nativeQuery = true)
    int consume(@Param("tokenHash") String tokenHash);

    /** Атомарно удаляет действующую непогашенную строку. Возвращает число удалённых строк. */
    @Modifying
    @Query(value = """
        delete from access_grant
        where id = :grantId
          and request_id = :requestId
          and consumed_at is null
          and expires_at > current_timestamp
        """, nativeQuery = true)
    int revoke(@Param("requestId") UUID requestId, @Param("grantId") UUID grantId);

    /** Удаляет связанные записи заявки одним запросом. */
    @Modifying
    @Query("""
    delete from AccessGrant g
    where g.request.id = :requestId
    """)
    void deleteAllByRequestId(@Param("requestId") UUID requestId);
}
