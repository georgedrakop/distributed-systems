package com.hua.mygov.statsworker;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Οι ρυθμίσεις {@code worker.*} του application.yaml. */
@ConfigurationProperties("worker")
public record WorkerProperties(
        String name,
        String group,
        Duration ackDelay,
        int simulateFailures,
        boolean replayDlt,
        Retry retry,
        Topics topics) {

    public record Retry(int maxRetries, Duration initialInterval) {}

    public record Topics(String changes, String stats) {

        /** Το Dead Letter Topic: εκεί πάνε τα μηνύματα που δεν επεξεργάστηκαν. */
        public String deadLetter() {
            return changes + ".DLT";
        }
    }
}
