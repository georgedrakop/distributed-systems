package com.hua.mygov.govapp.core.service.features.admin.live;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Ο producer: τι στέλνει στον Kafka και ότι ένας Kafka που δεν απαντά δεν επηρεάζει τον χρήστη.
 */
class StatsChangedToKafkaTest {

    @SuppressWarnings("unchecked")
    KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    StatsChangedToKafka producer = new StatsChangedToKafka(kafka, "govapp.changes");

    @Test
    void sends_departmentAsKey_andWhatAsValue() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        producer.publish(new StatsChanged(3L, "application.APPROVED"));

        verify(kafka).send("govapp.changes", "3", "application.APPROVED");
    }

    @Test
    void withoutDepartment_keyIsAll() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        producer.publish(new StatsChanged(null, "application.overdue"));

        verify(kafka).send("govapp.changes", "all", "application.overdue");
    }

    @Test
    void kafkaNotAnswering_doesNotThrow() {
        when(kafka.send(anyString(), anyString(), anyString())).thenThrow(new RuntimeException("max.block.ms"));

        assertThatCode(() -> producer.publish(new StatsChanged(1L, "report.SUBMITTED")))
                .doesNotThrowAnyException();
    }

    @Test
    void failedDelivery_doesNotThrow() {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        assertThatCode(() -> producer.publish(new StatsChanged(1L, "report.RESOLVED")))
                .doesNotThrowAnyException();
    }
}
