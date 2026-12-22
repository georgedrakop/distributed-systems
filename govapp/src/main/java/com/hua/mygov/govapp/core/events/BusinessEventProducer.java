package com.hua.mygov.govapp.core.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hua.mygov.govapp.core.correlation.CorrelationId;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Producer: γράφει κάθε {@link BusinessEvent} στο topic {@code govapp.changes}.
 * <ul>
 *   <li>{@code AFTER_COMMIT}: μόνο αν η αλλαγή γράφτηκε στη βάση· για αλλαγή που έκανε rollback δεν στέλνεται τίποτα.</li>
 *   <li>{@code @Async}: ο χρήστης δεν περιμένει τον Kafka. Αν ο Kafka είναι κάτω, η αλλαγή έχει ήδη σωθεί και
 *       καταγράφεται προειδοποίηση· ο consumer ξαναβρίσκει τη σωστή εικόνα με τον συγχρονισμό
 *       ({@link SnapshotPublisher}).</li>
 *   <li>Μήνυμα: key = τμήμα, value = JSON, headers {@code X-Correlation-Id}, {@code eventId}, {@code eventType}.</li>
 *   <li>{@code acks=all} και idempotent producer (application.yaml): ο broker δεν γράφει το ίδιο μήνυμα δύο φορές
 *       όταν ο producer ξαναστέλνει μετά από timeout.</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class BusinessEventProducer {

    private static final Logger LOG = LoggerFactory.getLogger(BusinessEventProducer.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    public BusinessEventProducer(KafkaTemplate<String, String> kafka, ObjectMapper json,
                                 @Value("${app.live.topic}") String topic) {
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
    }

    @Async("externalCallsExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(BusinessEvent event) {
        MDC.put(CorrelationId.MDC_KEY, event.correlationId());
        try {
            send(event).whenComplete((result, failure) -> {
                if (failure != null) {
                    LOG.warn("Δεν στάλθηκε στον Kafka: {} {} ({})", event.type(), event.eventId(), failure.getMessage());
                }
            });
        } catch (RuntimeException e) {
            // π.χ. ο Kafka δεν απαντά μέσα στο max.block.ms (2 s)
            LOG.warn("Kafka μη διαθέσιμος: {} {} ({})", event.type(), event.eventId(), e.getMessage());
        } finally {
            MDC.remove(CorrelationId.MDC_KEY);
        }
    }

    /** Στέλνει ένα γεγονός και επιστρέφει το αποτέλεσμα της αποστολής, για όποιον θέλει να το περιμένει. */
    public CompletableFuture<SendResult<String, String>> send(BusinessEvent event) {
        String value;
        try {
            value = json.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Σειριοποίηση " + event.type(), e);
        }
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, event.key(), value);
        header(record, CorrelationId.HEADER, event.correlationId());
        header(record, "eventId", event.eventId());
        header(record, "eventType", event.type());
        LOG.info("Producer: {} event={} key={}", event.type(), event.eventId(), event.key());
        return kafka.send(record);
    }

    private static void header(ProducerRecord<String, String> record, String name, String value) {
        if (value != null) {
            record.headers().add(name, value.getBytes(StandardCharsets.UTF_8));
        }
    }
}
