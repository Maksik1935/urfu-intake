package com.smi.intake.review.dao.repo;

import com.smi.intake.review.dao.entity.ReviewComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Чтение комментариев по времени и удаление вместе с заявкой. */
@Repository
public interface ReviewCommentRepository extends JpaRepository<ReviewComment, UUID> {

    /** Возвращает записи заявки от старых к новым. */
    List<ReviewComment> findAllByRequest_IdOrderByCreatedAtAsc(UUID requestId);

    /** Удаляет связанные записи заявки одним запросом. */
    @Modifying
    @Query("""
    delete from ReviewComment c
    where c.request.id = :requestId
    """)
    void deleteAllByRequestId(@Param("requestId") UUID requestId);
}
