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
    WorkerStats workerStats = new WorkerStats();
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    LiveListeners listeners = new LiveListeners(socket, traffic, workerStats, json);

    @Test
    void change_refreshesStatistics() {
        listeners.onChange("{\"type\":\"APPLICATION_STATUS_CHANGED\"}");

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
    void workerStats_areKept_andSent() {
        String message = """
                {"worker":"stats-worker-1","computedAt":"2026-12-22T10:00:03Z","lastEventId":"e9",
                 "lastEventType":"APPLICATION_STATUS_CHANGED","lastCorrelationId":"c9",
                 "processedEvents":12,"duplicatesIgnored":1,
                 "applicationsByStatus":{"PENDING":3,"APPROVED":5,"REJECTED":1},"overdueTotal":1,
                 "averageDecisionHours":2.5,"reportsByStatus":{"SUBMITTED":2},
                 "byDepartment":[{"departmentId":1,"departmentName":"Πολεοδομία","pending":3,"approved":5,
                                  "rejected":1,"overdue":1}],
                 "future":"αγνοείται"}
                """;

        listeners.onWorkerStats(message);

        WorkerStats.Snapshot s = workerStats.snapshot();
        assertThat(s.worker()).isEqualTo("stats-worker-1");
        assertThat(s.applicationsByStatus()).containsEntry("APPROVED", 5L);
        assertThat(s.byDepartment()).singleElement().extracting(WorkerStats.Department::pending).isEqualTo(3L);
        assertThat(s.duplicatesIgnored()).isEqualTo(1);
        verify(socket).workerStatsChanged();
    }

    @Test
    void olderWorkerStats_doNotReplaceNewer() {
        listeners.onWorkerStats("{\"worker\":\"w2\",\"computedAt\":\"2026-12-22T10:00:05Z\"}");
        listeners.onWorkerStats("{\"worker\":\"w1\",\"computedAt\":\"2026-12-22T10:00:01Z\"}");

        assertThat(workerStats.snapshot().worker()).isEqualTo("w2");
    }

    @Test
    void brokenMessage_isIgnored() {
        assertThatCode(() -> listeners.onCount("όχι JSON")).doesNotThrowAnyException();

        assertThat(traffic.snapshot().visitors()).isZero();
        verify(socket, never()).trafficChanged();

        assertThatCode(() -> listeners.onWorkerStats("όχι JSON")).doesNotThrowAnyException();
        assertThat(workerStats.snapshot()).isNull();
        verify(socket, never()).workerStatsChanged();
    }
}
