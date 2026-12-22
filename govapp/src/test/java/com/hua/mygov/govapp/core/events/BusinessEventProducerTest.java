package com.hua.mygov.govapp.core.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hua.mygov.govapp.core.correlation.CorrelationId;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Ο producer: τι γράφει στον Kafka (key, JSON, headers) και ότι ένας Kafka που δεν απαντά δεν επηρεάζει τον χρήστη.
 */
class BusinessEventProducerTest {

    @SuppressWarnings("unchecked")
    KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    BusinessEventProducer producer = new BusinessEventProducer(kafka, json, "govapp.changes");

    BusinessEvent approved = new BusinessEvent(1, "e-1", BusinessEvent.APPLICATION_STATUS_CHANGED,
            Instant.parse("2026-12-22T10:00:00Z"), "corr-1", 3L, "Πολεοδομία", 42L, "PENDING", "APPROVED",
            false, Instant.parse("2026-12-20T10:00:00Z"), Instant.parse("2026-12-22T10:00:00Z"), null, null);

    @Test
    @SuppressWarnings("unchecked")
    void sends_departmentAsKey_jsonAsValue_andHeaders() throws Exception {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));

        producer.publish(approved);

        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(sent.capture());
        ProducerRecord<String, String> record = sent.getValue();
        assertThat(record.topic()).isEqualTo("govapp.changes");
        assertThat(record.key()).isEqualTo("3");
        assertThat(header(record, CorrelationId.HEADER)).isEqualTo("corr-1");
        assertThat(header(record, "eventId")).isEqualTo("e-1");
        assertThat(header(record, "eventType")).isEqualTo("APPLICATION_STATUS_CHANGED");

        JsonNode body = json.readTree(record.value());
        assertThat(body.path("schemaVersion").asInt()).isEqualTo(1);
        assertThat(body.path("eventId").asText()).isEqualTo("e-1");
        assertThat(body.path("toStatus").asText()).isEqualTo("APPROVED");
        assertThat(body.path("occurredAt").asText()).isEqualTo("2026-12-22T10:00:00Z");
        assertThat(body.has("applications")).isFalse();            // τα κενά πεδία δεν γράφονται
    }

    @Test
    @SuppressWarnings("unchecked")
    void withoutDepartment_keyIsAll() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));
        BusinessEvent noDepartment = new BusinessEvent(1, "e-2", BusinessEvent.REPORT_STATUS_CHANGED,
                Instant.now(), "corr-2", null, null, 7L, null, "SUBMITTED", null, null, null, null, null);

        producer.publish(noDepartment);

        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(sent.capture());
        assertThat(sent.getValue().key()).isEqualTo("all");
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaDown_doesNotThrow() {
        when(kafka.send(any(ProducerRecord.class))).thenThrow(new RuntimeException("timeout"));

        assertThatCode(() -> producer.publish(approved)).doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedSend_doesNotThrow() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.failedFuture(new RuntimeException("x")));

        assertThatCode(() -> producer.publish(approved)).doesNotThrowAnyException();
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
