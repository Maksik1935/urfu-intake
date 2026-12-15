package com.smi.intake.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Показывает, завершился ли запуск приложения и начальная настройка демо. */
@RestController
@RequiredArgsConstructor
public class ReadinessController {

    private final ApplicationAvailability availability;

    /** Возвращает 200 после запуска Spring Boot и выполнения ApplicationRunner. */
    @GetMapping("/ready")
    public ResponseEntity<Void> ready() {
        var state = availability.getReadinessState();
        return ResponseEntity.status(state == ReadinessState.ACCEPTING_TRAFFIC
                ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).build();
    }
}
