package com.smi.intake.retention;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Сроки хранения черновиков и отправленных заявок из конфигурации. */
@Getter @Setter
@Component
@ConfigurationProperties(prefix = "app.retention")
public class RetentionProperties {

    private Duration draft = Duration.ofDays(7);
    private Duration submitted = Duration.ofDays(30);
}
