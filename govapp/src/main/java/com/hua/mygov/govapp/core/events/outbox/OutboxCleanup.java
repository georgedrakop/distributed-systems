package com.hua.mygov.govapp.core.events.outbox;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Μία φορά τη μέρα σβήνει τα SENT που είναι παλαιότερα από το retention. Τα PENDING δεν σβήνονται ποτέ. */
@Component
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxCleanup {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxCleanup.class);

    private final OutboxEventRepository repository;
    private final Clock clock;
    private final Duration retention;

    public OutboxCleanup(
            OutboxEventRepository repository,
            Clock clock,
            @Value("${app.outbox.retention:7d}") Duration retention) {
        this.repository = repository;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${app.outbox.cleanup-cron:0 30 3 * * *}")
    @Transactional
    public void deleteOldSent() {
        int deleted = repository.deleteOlderThan(OutboxEvent.Status.SENT, clock.instant().minus(retention));
        if (deleted > 0) {
            LOG.info("Outbox: σβήστηκαν {} γεγονότα SENT παλαιότερα από {}", deleted, retention);
        }
    }
}