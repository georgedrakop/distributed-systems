package com.hua.mygov.govapp.core.events.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hua.mygov.govapp.core.events.BusinessEvent;
import com.hua.mygov.govapp.core.events.BusinessEventProducer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

/** Α7: το relay στέλνει με τη σειρά, κρατά PENDING σε αποτυχία, και ξαναστέλνει το ίδιο eventId όταν επανέλθει ο Kafka. */
class OutboxRelayTest {
    final Instant T0 = Instant.now();
    ObjectMapper json = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    BusinessEventProducer producer = mock(BusinessEventProducer.class);

    OutboxRelay relayAt(Instant now) {
        return new OutboxRelay(
                repository,
                producer,
                json,
                mock(PlatformTransactionManager.class),
                Clock.fixed(now, ZoneOffset.UTC),
                100,
                Duration.ofSeconds(60),
                Duration.ZERO);
    }

    OutboxEvent row(String eventId) throws Exception {
        BusinessEvent event = new BusinessEvent(
                1,
                eventId,
                BusinessEvent.APPLICATION_STATUS_CHANGED,
                T0,
                "corr-1",
                3L,
                "Δημοτολόγιο",
                42L,
                "PENDING",
                "APPROVED",
                false,
                T0,
                T0,
                null,
                null);
        return new OutboxEvent(eventId, event.type(), event.key(), json.writeValueAsString(event));
    }

    @Test
    @DisplayName("Kafka διαθέσιμος: όλες οι γραμμές γίνονται SENT, με τη σειρά")
    void kafkaUp_allSent_inOrder() throws Exception {
        OutboxEvent a = row("e-1");
        OutboxEvent b = row("e-2");
        when(repository.lockPending(100)).thenReturn(List.of(a, b));
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));

        int sent = relayAt(T0.plusSeconds(1)).relayBatch();

        assertThat(sent).isEqualTo(2);
        assertThat(a.getStatus()).isEqualTo(OutboxEvent.Status.SENT);
        assertThat(b.getStatus()).isEqualTo(OutboxEvent.Status.SENT);
    }

    @Test
    @DisplayName("Kafka κάτω: μένει PENDING, attempts = 1, νέα προσπάθεια σε 1s, και η δέσμη σταματά")
    void kafkaDown_staysPending_withBackoff_andStopsBatch() throws Exception {
        OutboxEvent a = row("e-1");
        OutboxEvent b = row("e-2");
        when(repository.lockPending(100)).thenReturn(List.of(a, b));
        when(producer.send(any()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        Instant now = T0.plusSeconds(1);
        int sent = relayAt(now).relayBatch();

        assertThat(sent).isZero();
        assertThat(a.getStatus()).isEqualTo(OutboxEvent.Status.PENDING);
        assertThat(a.getAttempts()).isEqualTo(1);
        assertThat(a.getNextAttemptAt()).isEqualTo(now.plusSeconds(1));
        assertThat(b.getAttempts()).as("η δεύτερη δεν δοκιμάστηκε").isZero();
        verify(producer, times(1)).send(any());
    }

    @Test
    @DisplayName("Επαναφορά: μετά την αποτυχία, όταν έρθει η ώρα, στέλνεται το ΙΔΙΟ eventId και γίνεται SENT")
    void recovery_resendsSameEventId_once() throws Exception {
        OutboxEvent a = row("e-1");
        when(repository.lockPending(100)).thenReturn(List.of(a));
        when(producer.send(any()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")))
                .thenReturn(CompletableFuture.completedFuture(null));

        relayAt(T0.plusSeconds(1)).relayBatch();
        int tooEarly = relayAt(T0.plusMillis(1500)).relayBatch();
        int sent = relayAt(T0.plusSeconds(2)).relayBatch();

        assertThat(tooEarly).as("πριν την ώρα της δεν ξαναστέλνεται").isZero();
        assertThat(sent).isEqualTo(1);
        assertThat(a.getStatus()).isEqualTo(OutboxEvent.Status.SENT);
        verify(producer, times(2)).send(argThat(e -> "e-1".equals(e.eventId())));
    }

    @Test
    @DisplayName("Backoff: 1, 2, 4 ... με όριο τα 60s")
    void backoff_doublesUpToMax() {
        OutboxRelay relay = relayAt(T0);
        assertThat(relay.backoff(0)).isEqualTo(Duration.ofSeconds(1));
        assertThat(relay.backoff(1)).isEqualTo(Duration.ofSeconds(2));
        assertThat(relay.backoff(2)).isEqualTo(Duration.ofSeconds(4));
        assertThat(relay.backoff(9)).isEqualTo(Duration.ofSeconds(60));
    }
}