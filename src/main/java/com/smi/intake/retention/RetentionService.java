package com.smi.intake.retention;

import com.smi.intake.request.dao.entity.IntakeRequest;
import com.smi.intake.request.dao.repo.IntakeRequestRepository;
import com.smi.intake.request.svc.RequestDeletionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** По расписанию удаляет заявки с истёкшим сроком хранения. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetentionService {

    private final IntakeRequestRepository requestRepository;
    private final RequestDeletionService deletionService;
    private final RetentionProperties properties;

    /** Применяет сроки хранения к черновикам и отправленным заявкам. */
    @Scheduled(cron = "${app.retention.cleanup-cron:0 0 * * * *}")
    @Transactional
    public void purgeExpired() {
        Instant now = Instant.now();

        List<IntakeRequest> expired = requestRepository.findExpiredForUpdate(
                now.minus(properties.getDraft()),
                now.minus(properties.getSubmitted())
        );

        for (IntakeRequest request : expired) {
            log.info("Deleting request {} due to retention policy", request.getId());
            deletionService.delete(request.getId(), "retention");
        }
    }
}
