package com.hua.mygov.statsworker;

import java.time.Clock;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * Topics και πολιτική αποτυχιών του worker.
 * <ul>
 *   <li>Προσωρινή αποτυχία (βάση, Kafka, σκόπιμη αποτυχία): έως {@code worker.retry.max-retries} επαναλήψεις με
 *       αναμονή 1, 2, 4 s. Αν αποτύχει και η τελευταία, το μήνυμα πάει στο {@code govapp.changes.DLT}.</li>
 *   <li>Άκυρο μήνυμα ({@link InvalidEventException}): κατευθείαν στο DLT, η επανάληψη δεν θα βοηθούσε.</li>
 *   <li>Το DLT κρατά το αρχικό μήνυμα με headers για την αιτία ({@code kafka_dlt-exception-*}),
 *       το αρχικό partition και offset. Μετά το ack του handler το offset προχωρά: ένα κακό μήνυμα δεν μπλοκάρει
 *       το partition.</li>
 * </ul>
 */
@Configuration
public class KafkaConfig {

    private static final Logger LOG = LoggerFactory.getLogger(KafkaConfig.class);
    static final long SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000;
    static final long THIRTY_DAYS_MS = 30L * 24 * 60 * 60 * 1000;

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Ίδιες ρυθμίσεις με το govapp (KafkaTopicsConfig): όποιος ξεκινήσει πρώτος το δημιουργεί. */
    @Bean
    NewTopic changesTopic(WorkerProperties properties) {
        return TopicBuilder.name(properties.topics().changes())
                .partitions(3)
                .replicas(1)
                .config("retention.ms", String.valueOf(SEVEN_DAYS_MS))
                .build();
    }

    /** Ίδιος αριθμός partitions με το αρχικό: το μήνυμα πάει στο ίδιο partition του DLT. */
    @Bean
    NewTopic deadLetterTopic(WorkerProperties properties) {
        return TopicBuilder.name(properties.topics().deadLetter())
                .partitions(3)
                .replicas(1)
                .config("retention.ms", String.valueOf(THIRTY_DAYS_MS))
                .build();
    }

    @Bean
    NewTopic statsTopic(WorkerProperties properties) {
        return TopicBuilder.name(properties.topics().stats())
                .partitions(1)
                .replicas(1)
                .compact()
                .build();
    }

    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafka, WorkerProperties properties) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka);
        var backOff = new ExponentialBackOffWithMaxRetries(properties.retry().maxRetries());
        backOff.setInitialInterval(properties.retry().initialInterval().toMillis());
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(10_000);

        var handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(InvalidEventException.class);
        handler.setRetryListeners(new RetryListener() {
            @Override
            public void failedDelivery(ConsumerRecord<?, ?> record, Exception ex, int deliveryAttempt) {
                LOG.warn("failed attempt={} partition={} offset={}: {}",
                        deliveryAttempt, record.partition(), record.offset(), rootMessage(ex));
            }

            @Override
            public void recovered(ConsumerRecord<?, ?> record, Exception ex) {
                LOG.error("dead-letter topic={} partition={} offset={}: {}",
                        properties.topics().deadLetter(), record.partition(), record.offset(), rootMessage(ex));
            }
        });
        return handler;
    }

    private static String rootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
