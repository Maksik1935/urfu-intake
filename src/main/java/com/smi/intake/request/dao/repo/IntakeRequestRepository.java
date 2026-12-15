package com.smi.intake.request.dao.repo;

import com.smi.intake.request.dao.entity.IntakeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Запросы с ограничением по владельцу или reviewer и блокировкой для изменений. */
@Repository
public interface IntakeRequestRepository extends JpaRepository<IntakeRequest, UUID> {

    /** Возвращает заявки от новых к старым. */
    List<IntakeRequest> findAllByOrderByCreatedAtDesc();

    /** Ищет заявку по идентификатору и владельцу. */
    @Query(value = """
    select *
    from intake_request
    where id = :requestId
      and client_id = :clientId
    """, nativeQuery = true)
    Optional<IntakeRequest> findForClient(@Param("requestId") UUID requestId, @Param("clientId") UUID clientId);

    /** Блокирует заявку клиента перед изменением. */
    @Query(value = """
    select *
    from intake_request
    where id = :requestId
      and client_id = :clientId
    for update
    """, nativeQuery = true)
    Optional<IntakeRequest> findForClientForUpdate(@Param("requestId") UUID requestId, @Param("clientId") UUID clientId);

    /** Возвращает отправленные заявки назначенного reviewer. */
    @Query(value = """
    select *
    from intake_request
    where reviewer_id = :reviewerId
      and submission_status = 'SUBMITTED'
    order by submitted_at desc
    """, nativeQuery = true)
    List<IntakeRequest> findAllForReviewer(@Param("reviewerId") UUID reviewerId);

    /** Проверяет, что отправленная заявка назначена reviewer. */
    @Query(value = """
    select *
    from intake_request
    where id = :requestId
      and reviewer_id = :reviewerId
      and submission_status = 'SUBMITTED'
    """, nativeQuery = true)
    Optional<IntakeRequest> findForReviewer(@Param("requestId") UUID requestId, @Param("reviewerId") UUID reviewerId);

    /** Проверяет назначение и блокирует строку отправленной заявки. */
    @Query(value = """
    select *
    from intake_request
    where id = :requestId
      and reviewer_id = :reviewerId
      and submission_status = 'SUBMITTED'
    for update
    """, nativeQuery = true)
    Optional<IntakeRequest> findForReviewerForUpdate(@Param("requestId") UUID requestId, @Param("reviewerId") UUID reviewerId);

    /** Блокирует заявку до завершения транзакции. */
    @Query(value = """
    select *
    from intake_request
    where id = :requestId
    for update
    """, nativeQuery = true)
    Optional<IntakeRequest> findByIdForUpdate(@Param("requestId") UUID requestId);

    /** Выбирает и блокирует заявки с истёкшим сроком. */
    @Query(value = """
    select *
    from intake_request
    where (submission_status = 'DRAFT'
           and coalesce(updated_at, created_at) < :draftCutoff)
       or (submission_status = 'SUBMITTED'
           and submitted_at < :submittedCutoff)
    for update
    """, nativeQuery = true)
    List<IntakeRequest> findExpiredForUpdate(@Param("draftCutoff") Instant draftCutoff, @Param("submittedCutoff") Instant submittedCutoff);
}
