package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.service.features.admin.StatisticsService;
import com.hua.mygov.govapp.core.service.features.admin.live.TrafficTotals;
import com.hua.mygov.govapp.core.service.features.admin.live.WorkerStats;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * GET /admin/live.json: ίδια δεδομένα με το WebSocket, χωρίς cache.
 */
class AdminLiveMvcControllerTest {

    StatisticsService statistics = mock(StatisticsService.class);
    TrafficTotals traffic = new TrafficTotals();
    WorkerStats workerStats = new WorkerStats();
    AdminLiveMvcController controller = new AdminLiveMvcController(statistics, traffic, workerStats);

    @Test
    void returnsStatsAndTraffic_withoutCache() {
        Statistics stats = new Statistics(Map.of(Applicationstatus.PENDING, 2L), List.of(), null, 0, Map.of());
        when(statistics.computeStatistics()).thenReturn(stats);

        ResponseEntity<Map<String, Object>> response = controller.liveSnapshot();

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        assertThat(response.getBody()).containsEntry("stats", stats);
        assertThat(response.getBody().get("traffic")).isInstanceOf(TrafficTotals.Traffic.class);
        assertThat(response.getBody()).containsEntry("workerStats", null);   // ο worker δεν έχει στείλει ακόμα
    }
}
