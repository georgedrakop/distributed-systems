package com.hua.mygov.statsworker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Γράφει τα στατιστικά στο topic {@code govapp.stats} (κλειδί {@code all}, το topic είναι compact και κρατά
 * το τελευταίο). Περιμένει την επιβεβαίωση του broker: αν αποτύχει, το γεγονός δεν παίρνει ack και ξαναδοκιμάζεται.
 */
@Component
public class StatsPublisher {

    static final String CORRELATION_HEADER = "X-Correlation-Id";

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    public StatsPublisher(KafkaTemplate<String, String> kafka, ObjectMapper json, WorkerProperties properties) {
        this.kafka = kafka;
        this.json = json;
        this.topic = properties.topics().stats();
    }

    public void publish(StatsSnapshot stats) throws Exception {
        String value;
        try {
            value = json.writeValueAsString(stats);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Σειριοποίηση στατιστικών", e);
        }
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, "all", value);
        if (stats.lastCorrelationId() != null) {
            record.headers().add(CORRELATION_HEADER, stats.lastCorrelationId().getBytes(StandardCharsets.UTF_8));
        }
        kafka.send(record).get(10, TimeUnit.SECONDS);
    }
}
