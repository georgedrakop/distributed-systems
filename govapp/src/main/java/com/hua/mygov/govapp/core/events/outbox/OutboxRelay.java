package com.hua.mygov.govapp.core.events.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hua.mygov.govapp.core.correlation.CorrelationId;
import com.hua.mygov.govapp.core.events.BusinessEvent;
import com.hua.mygov.govapp.core.events.BusinessEventProducer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Στέλνει στον Kafka τα γεγονότα του outbox, με τη σειρά που γράφτηκαν.
 *
 * Σε κάθε γύρο κλειδώνει έως {@code batch-size} γραμμές PENDING με FOR UPDATE SKIP LOCKED
 * (δύο instances δεν παίρνουν τις ίδιες), στέλνει μία μία και περιμένει το ack. Στην πρώτη
 * αποτυχία ή στην πρώτη γραμμή που δεν είναι ακόμα η ώρα της σταματά, ώστε να μη χαλάσει η
 * σειρά ανά τμήμα. Ένα γεγονός δεν πετιέται ποτέ.
 */
@Component
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final BusinessEventProducer producer;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int batchSize;
    private final Duration maxBackoff;
    private final Duration debugDelayAfterSend;

    public OutboxRelay(
            OutboxEventRepository repository,
            BusinessEventProducer producer,
            ObjectMapper json,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${app.outbox.batch-size:100}") int batchSize,
            @Value("${app.outbox.max-backoff:60s}") Duration maxBackoff,
            @Value("${app.outbox.debug-delay-after-send:0s}") Duration debugDelayAfterSend) {
        this.repository = repository;
        this.producer = producer;
        this.json = json;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.batchSize = batchSize;
        this.maxBackoff = maxBackoff;
        this.debugDelayAfterSend = debugDelayAfterSend;
    }

    @Scheduled(fixedDelayString = "${app.outbox.interval:1s}")
    public void relay() {
        Integer sent = tx.execute(status -> relayBatch());
        if (sent != null && sent > 0) {
            LOG.debug("Outbox: στάλθηκαν {} γεγονότα", sent);
        }
    }

    /** Ένας γύρος. Πρέπει να τρέχει μέσα σε συναλλαγή (το καλεί η {@link #relay()}). */
    int relayBatch() {
        Instant now = clock.instant();
        int sent = 0;
        for (OutboxEvent row : repository.lockPending(batchSize)) {
            if (row.getNextAttemptAt().isAfter(now)) {
                break; // δεν είναι ακόμα η ώρα της, δεν προσπερνάμε για να μείνει η σειρά
            }
            BusinessEvent event = read(row);
            MDC.put(CorrelationId.MDC_KEY, event.correlationId());
            try {
                producer.send(event).get(5, TimeUnit.SECONDS);
                pauseForDemo();
                row.markSent();
                sent++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failed(row, e, now);
                break;
            } catch (ExecutionException e) {
                failed(row, e.getCause() == null ? e : e.getCause(), now);
                break;
            } catch (Exception e) {
                failed(row, e, now);
                break;
            } finally {
                MDC.remove(CorrelationId.MDC_KEY);
            }
        }
        return sent;
    }

    private void failed(OutboxEvent row, Throwable error, Instant now) {
        Duration wait = backoff(row.getAttempts());
        row.markFailed(error.getClass().getSimpleName() + ": " + error.getMessage(), now.plus(wait));
        LOG.warn(
                "Outbox: το {} δεν στάλθηκε (προσπάθεια {}), ξανά σε {} s: {}",
                row.getEventId(),
                row.getAttempts(),
                wait.toSeconds(),
                error.getMessage());
    }

    /** 1, 2, 4, 8... s, έως το max-backoff. */
    Duration backoff(int attemptsSoFar) {
        Duration wait = Duration.ofSeconds(1L << Math.min(attemptsSoFar, 10));
        return wait.compareTo(maxBackoff) > 0 ? maxBackoff : wait;
    }

    private BusinessEvent read(OutboxEvent row) {
        try {
            return json.readValue(row.getPayload(), BusinessEvent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Μη αναγνώσιμο outbox " + row.getEventId(), e);
        }
    }

    private void pauseForDemo() throws InterruptedException {
        if (!debugDelayAfterSend.isZero()) {
            Thread.sleep(debugDelayAfterSend.toMillis());
        }
    }
}