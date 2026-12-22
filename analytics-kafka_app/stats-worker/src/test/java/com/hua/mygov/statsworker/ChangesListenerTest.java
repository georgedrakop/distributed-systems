package com.hua.mygov.statsworker;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.kafka.support.Acknowledgment;

/**
 * Η σειρά βάση → δημοσίευση → ack, οι διπλές παραδόσεις και οι αποτυχίες, χωρίς Kafka και χωρίς βάση.
 */
class ChangesListenerTest {

    StatsStore store = mock(StatsStore.class);
    StatsPublisher publisher = mock(StatsPublisher.class);
    Acknowledgment ack = mock(Acknowledgment.class);
    EventParser parser = new EventParser(new ObjectMapper().registerModule(new JavaTimeModule()));
    Clock clock = Clock.fixed(Instant.parse("2026-12-22T10:00:05Z"), ZoneOffset.UTC);
    StatsSnapshot stats = new StatsSnapshot("w1", clock.instant(), "e-1", "APPLICATION_OVERDUE", "c-1", 1, 0,
            Map.of(), 0, null, Map.of(), List.of());

    String event = """
            {"schemaVersion":1,"eventId":"e-1","type":"APPLICATION_OVERDUE","occurredAt":"2026-12-22T10:00:00Z",
             "correlationId":"c-1","departmentId":3,"entityId":42}
            """;

    ChangesListener listener(int simulateFailures) {
        var properties = new WorkerProperties("w1", "stats-worker", Duration.ZERO, simulateFailures, false,
                new WorkerProperties.Retry(3, Duration.ofSeconds(1)),
                new WorkerProperties.Topics("govapp.changes", "govapp.stats"));
        return new ChangesListener(properties, parser, store, publisher, clock);
    }

    ConsumerRecord<String, String> record(String value) {
        var record = new ConsumerRecord<>("govapp.changes", 1, 17L, "3", value);
        record.headers().add(ChangesListener.CORRELATION_HEADER, "c-1".getBytes(StandardCharsets.UTF_8));
        return record;
    }

    @Test
    void newEvent_isAppliedThenPublished_thenAcked() throws Exception {
        when(store.apply(any(), eq("w1"), eq(1), eq(17L))).thenReturn(true);
        when(store.snapshot(eq("w1"), any(), any())).thenReturn(stats);

        listener(0).onEvent(record(event), ack);

        InOrder order = inOrder(store, publisher, ack);
        order.verify(store).apply(any(), eq("w1"), eq(1), eq(17L));
        order.verify(publisher).publish(stats);
        order.verify(ack).acknowledge();
    }

    @Test
    void duplicate_changesNothing_butIsAcked() throws Exception {
        when(store.apply(any(), anyString(), anyInt(), anyLong())).thenReturn(false);
        when(store.snapshot(anyString(), any(), any())).thenReturn(stats);

        listener(0).onEvent(record(event), ack);

        verify(publisher).publish(stats);
        verify(ack).acknowledge();
    }

    @Test
    void databaseFailure_isNotAcked_soKafkaRedelivers() throws Exception {
        when(store.apply(any(), anyString(), anyInt(), anyLong())).thenThrow(new IllegalStateException("βάση κάτω"));

        assertThatThrownBy(() -> listener(0).onEvent(record(event), ack)).isInstanceOf(IllegalStateException.class);

        verify(publisher, never()).publish(any());
        verify(ack, never()).acknowledge();
    }

    @Test
    void publishFailure_isNotAcked() throws Exception {
        when(store.apply(any(), anyString(), anyInt(), anyLong())).thenReturn(true);
        when(store.snapshot(anyString(), any(), any())).thenReturn(stats);
        org.mockito.Mockito.doThrow(new IllegalStateException("Kafka κάτω")).when(publisher).publish(any());

        assertThatThrownBy(() -> listener(0).onEvent(record(event), ack)).isInstanceOf(IllegalStateException.class);

        verify(ack, never()).acknowledge();
    }

    @Test
    void invalidMessage_isRejected_withoutTouchingTheDatabase() {
        assertThatThrownBy(() -> listener(0).onEvent(record("application.APPROVED"), ack))
                .isInstanceOf(InvalidEventException.class);

        verifyNoInteractions(store, publisher, ack);
    }

    @Test
    void simulatedFailures_failFirstAttempts_thenSucceed() throws Exception {
        when(store.apply(any(), anyString(), anyInt(), anyLong())).thenReturn(true);
        when(store.snapshot(anyString(), any(), any())).thenReturn(stats);
        ChangesListener failingTwice = listener(2);

        assertThatThrownBy(() -> failingTwice.onEvent(record(event), ack)).hasMessageContaining("1/2");
        assertThatThrownBy(() -> failingTwice.onEvent(record(event), ack)).hasMessageContaining("2/2");
        failingTwice.onEvent(record(event), ack);

        verify(ack).acknowledge();
    }
}
