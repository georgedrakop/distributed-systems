package com.hua.mygov.statsworker;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

/**
 * Επανεπεξεργασία του DLT, μόνο όταν το ζητήσουμε ({@code WORKER_REPLAY_DLT=true}): τα μηνύματα που απέτυχαν για
 * προσωρινό λόγο (π.χ. η βάση ήταν κάτω) ξαναγράφονται στο {@code govapp.changes} με το ίδιο key και eventId.
 * Αν είχαν τελικά εφαρμοστεί, το {@code processed_event} τα αναγνωρίζει ως διπλά. Τα άκυρα μηνύματα μένουν στο DLT
 * για να τα δει άνθρωπος· αν ξαναστέλνονταν, θα γύριζαν πάλι εκεί.
 */
@Component
public class DeadLetterReplay {

    private static final Logger LOG = LoggerFactory.getLogger(DeadLetterReplay.class);

    private final KafkaTemplate<String, String> kafka;
    private final WorkerProperties properties;

    public DeadLetterReplay(KafkaTemplate<String, String> kafka, WorkerProperties properties) {
        this.kafka = kafka;
        this.properties = properties;
    }

    @KafkaListener(
            topics = "${worker.topics.changes}.DLT",
            groupId = "${worker.group}-dlt-replay",
            autoStartup = "${worker.replay-dlt:false}")
    public void replay(ConsumerRecord<String, String> record, Acknowledgment ack) throws Exception {
        if (isInvalidEvent(record)) {
            LOG.warn("dlt-skip partition={} offset={}: άκυρο μήνυμα, μένει στο DLT", record.partition(), record.offset());
            ack.acknowledge();
            return;
        }
        ProducerRecord<String, String> again =
                new ProducerRecord<>(properties.topics().changes(), record.key(), record.value());
        Header correlation = record.headers().lastHeader(ChangesListener.CORRELATION_HEADER);
        if (correlation != null) {
            again.headers().add(correlation);
        }
        kafka.send(again).get(10, TimeUnit.SECONDS);
        ack.acknowledge();
        LOG.info("dlt-replay partition={} offset={} -> {}", record.partition(), record.offset(), again.topic());
    }

    static boolean isInvalidEvent(ConsumerRecord<String, String> record) {
        for (String name : new String[] {
            KafkaHeaders.DLT_EXCEPTION_FQCN, KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN, KafkaHeaders.DLT_EXCEPTION_MESSAGE
        }) {
            Header header = record.headers().lastHeader(name);
            if (header != null
                    && new String(header.value(), StandardCharsets.UTF_8).contains(InvalidEventException.class.getSimpleName())) {
                return true;
            }
        }
        return false;
    }
}
