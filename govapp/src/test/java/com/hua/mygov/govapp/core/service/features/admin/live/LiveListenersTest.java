package com.hua.mygov.govapp.core.service.features.admin.live;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Οι consumers, χωρίς Kafka: καλούμε απευθείας τις μεθόδους όπως θα τις καλούσε ο @KafkaListener.
 */
class LiveListenersTest {

    AdminLiveSocket socket = mock(AdminLiveSocket.class);
    TrafficTotals traffic = new TrafficTotals();
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    LiveListeners listeners = new LiveListeners(socket, traffic, json);

    @Test
    void change_refreshesStatistics() {
        listeners.onChange("application.APPROVED");

        verify(socket).statsChanged();
    }

    @Test
    void count_updatesTraffic_andNotifies() {
        // Όπως το γράφει ο worker του analytics-kafka_app, με ένα επιπλέον άγνωστο πεδίο.
        String message = """
                {"eventId":"e1","visitor":"πράσινο-λιοντάρι","replica":"analytics-api:8101","worker":"worker-1",
                 "partition":2,"offset":41,"total":17,"countedAt":"2026-12-22T09:10:05Z","extra":"αγνοείται"}
                """;

        listeners.onCount(message);

        TrafficTotals.Traffic t = traffic.snapshot();
        assertThat(t.visitors()).isEqualTo(1);
        assertThat(t.views()).isEqualTo(17);
        assertThat(t.lastViewAt()).isEqualTo(Instant.parse("2026-12-22T09:10:05Z"));
        verify(socket).trafficChanged();
    }

    @Test
    void brokenMessage_isIgnored() {
        assertThatCode(() -> listeners.onCount("όχι JSON")).doesNotThrowAnyException();

        assertThat(traffic.snapshot().visitors()).isZero();
        verify(socket, never()).trafficChanged();
    }
}
