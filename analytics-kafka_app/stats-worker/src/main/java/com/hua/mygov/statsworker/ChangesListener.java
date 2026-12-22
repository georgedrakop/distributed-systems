package com.hua.mygov.statsworker;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Consumer του {@code govapp.changes}. Για κάθε μήνυμα, με αυτή τη σειρά:
 * <ol>
 *   <li>έλεγχος σχήματος ({@link EventParser}). Άκυρο μήνυμα: κατευθείαν στο DLT, χωρίς επανάληψη·</li>
 *   <li>εφαρμογή στη βάση του worker σε μία συναλλαγή, μαζί με το eventId ({@link StatsStore#apply}).
 *       Αν το eventId έχει ήδη εφαρμοστεί, είναι διπλή παράδοση και δεν αλλάζει τίποτα·</li>
 *   <li>δημοσίευση των στατιστικών στο {@code govapp.stats}·</li>
 *   <li>ack: μόνο τώρα ο Kafka μαθαίνει ότι το μήνυμα επεξεργάστηκε.</li>
 * </ol>
 * Αν η διεργασία πέσει πριν από το ack, ο Kafka ξαναδίνει το μήνυμα (σε αυτόν ή σε άλλον worker): at-least-once
 * παράδοση, και το {@code processed_event} κάνει το αποτέλεσμα να μετρά μία φορά (effectively once στη βάση).
 * Μια εξαίρεση ξαναδοκιμάζεται από τον {@code DefaultErrorHandler} ({@link KafkaConfig}) και μετά πάει στο DLT.
 */
@Component
public class ChangesListener implements ConsumerSeekAware {

    private static final Logger LOG = LoggerFactory.getLogger(ChangesListener.class);
    static final String CORRELATION_HEADER = "X-Correlation-Id";

    private final WorkerProperties properties;
    private final EventParser parser;
    private final StatsStore store;
    private final StatsPublisher publisher;
    private final Clock clock;
    /** Για το demo αστοχιών: πόσες φορές έχει αποτύχει σκόπιμα κάθε μήνυμα (partition-offset). */
    private final Map<String, Integer> simulatedAttempts = new ConcurrentHashMap<>();

    public ChangesListener(WorkerProperties properties, EventParser parser, StatsStore store,
            StatsPublisher publisher, Clock clock) {
        this.properties = properties;
        this.parser = parser;
        this.store = store;
        this.publisher = publisher;
        this.clock = clock;
    }

    @KafkaListener(topics = "${worker.topics.changes}", groupId = "${worker.group}")
    public void onEvent(ConsumerRecord<String, String> record, Acknowledgment ack) throws Exception {
        MDC.put("correlationId", correlationId(record));
        try {
            String position = record.partition() + "-" + record.offset();
            simulateFailure(position);

            WorkerEvent event = parser.parse(record.value());
            boolean applied = store.apply(event, properties.name(), record.partition(), record.offset());
            if (applied) {
                LOG.info("applied worker={} type={} event={} key={} partition={} offset={}",
                        properties.name(), event.type(), event.eventId(), record.key(),
                        record.partition(), record.offset());
                waitBeforeAck(event);
            } else {
                LOG.warn("duplicate worker={} event={} partition={} offset={}: έχει ήδη εφαρμοστεί, αγνοείται",
                        properties.name(), event.eventId(), record.partition(), record.offset());
            }

            publisher.publish(store.snapshot(properties.name(), event, clock.instant()));
            ack.acknowledge();
            simulatedAttempts.remove(position);
            LOG.info("acked partition={} offset={}", record.partition(), record.offset());
        } finally {
            MDC.remove("correlationId");
        }
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        LOG.info("assigned worker={} partitions={}", properties.name(), assignments.keySet());
    }

    @Override
    public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
        LOG.info("revoked worker={} partitions={}", properties.name(), partitions);
    }

    private void simulateFailure(String position) {
        int failures = properties.simulateFailures();
        if (failures <= 0) {
            return;
        }
        int attempt = simulatedAttempts.merge(position, 1, Integer::sum);
        if (attempt <= failures) {
            throw new IllegalStateException("Σκόπιμη αποτυχία " + attempt + "/" + failures + " (WORKER_SIMULATE_FAILURES)");
        }
    }

    /** Το «παράθυρο» του demo: η βάση έχει γραφτεί, ο Kafka δεν έχει πάρει ack. */
    private void waitBeforeAck(WorkerEvent event) throws InterruptedException {
        Duration delay = properties.ackDelay();
        if (delay == null || delay.isZero() || delay.isNegative()) {
            return;
        }
        LOG.warn("committed event={}: ack σε {} s (WORKER_ACK_DELAY). Τερματίστε τώρα τον worker για επαναπαράδοση.",
                event.eventId(), delay.toSeconds());
        Thread.sleep(delay.toMillis());
    }

    private static String correlationId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(CORRELATION_HEADER);
        return header == null ? "-" : new String(header.value(), StandardCharsets.UTF_8);
    }
}
