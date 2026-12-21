package com.hua.mygov.govapp.core.service.features.admin.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Producer: στέλνει κάθε {@link StatsChanged} στο topic {@code govapp.changes}.
 * <ul>
 *   <li>{@code AFTER_COMMIT}: μόνο αν η αλλαγή γράφτηκε στη βάση· για αλλαγή που έκανε rollback δεν στέλνεται τίποτα.</li>
 *   <li>{@code @Async}: ο χρήστης που έκανε την αλλαγή δεν περιμένει τον Kafka. Αν ο Kafka είναι κάτω,
 *       η αλλαγή έχει ήδη σωθεί και απλώς καταγράφεται μια προειδοποίηση.</li>
 *   <li>Κλειδί το τμήμα ({@code "all"} όταν αφορά πολλά): τα γεγονότα ενός τμήματος πάνε στο ίδιο partition.</li>
 * </ul>
 * Μήνυμα: key = {@code "3"}, value = {@code "application.APPROVED"}.
 */
@Component
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class StatsChangedToKafka {

    private static final Logger LOG = LoggerFactory.getLogger(StatsChangedToKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final String topic;

    public StatsChangedToKafka(KafkaTemplate<String, String> kafka, @Value("${app.live.topic}") String topic) {
        this.kafka = kafka;
        this.topic = topic;
    }

    @Async("externalCallsExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(StatsChanged event) {
        String key = event.departmentId() == null ? "all" : event.departmentId().toString();
        try {
            kafka.send(topic, key, event.what()).whenComplete((result, failure) -> {
                if (failure != null) {
                    LOG.warn("Δεν στάλθηκε στον Kafka ({}): {}", event.what(), failure.getMessage());
                }
            });
        } catch (RuntimeException e) {
            // π.χ. ο Kafka δεν απαντά μέσα στο max.block.ms (2 s)
            LOG.warn("Kafka μη διαθέσιμος ({}): {}", event.what(), e.getMessage());
        }
    }
}
