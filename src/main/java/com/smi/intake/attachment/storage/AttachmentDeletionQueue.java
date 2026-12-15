package com.smi.intake.attachment.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Очередь физического удаления файлов после коммита. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttachmentDeletionQueue {

    private final JdbcTemplate jdbc;
    private final AttachmentStorage storage;

    /** Ставит ключ в очередь в той же транзакции, что удаляет метаданные. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String storageKey) {
        jdbc.update("""
                insert into attachment_deletion (storage_key)
                values (?)
                on conflict do nothing
                """, storageKey);
    }

    /** Удаляет файлы по зафиксированным записям. Ошибки повторяет на следующем проходе. */
    @Scheduled(fixedDelay = 5000)
    public void deleteQueuedFiles() {
        var keys = jdbc.queryForList("""
                select storage_key from attachment_deletion order by queued_at
                """, String.class);

        for (String key : keys) {
            try {
                storage.delete(key);
                jdbc.update("delete from attachment_deletion where storage_key = ?", key);
            } catch (RuntimeException e) {
                log.warn("Could not remove attachment {}. Will retry.", key, e);
            }
        }
    }
}
