package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.core.service.features.admin.StatisticsService;
import com.hua.mygov.govapp.core.service.features.admin.live.TrafficTotals;
import com.hua.mygov.govapp.core.service.features.admin.live.WorkerStats;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Η τρέχουσα εικόνα του πίνακα admin με απλό HTTP GET, για όταν το WebSocket {@code /admin/live} δεν ανοίγει
 * (proxy, firewall). Ίδιο περιεχόμενο με τα μηνύματα του WebSocket:
 * <pre>{"stats": {...Statistics...}, "traffic": {...TrafficTotals.Traffic...}, "workerStats": {...} ή null}</pre>
 */
@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminLiveMvcController {

    private final StatisticsService statisticsService;
    private final TrafficTotals trafficTotals;
    private final WorkerStats workerStats;

    public AdminLiveMvcController(final StatisticsService statisticsService, final TrafficTotals trafficTotals,
                                  final WorkerStats workerStats) {
        if (statisticsService == null) throw new NullPointerException();
        if (trafficTotals == null) throw new NullPointerException();
        if (workerStats == null) throw new NullPointerException();
        this.statisticsService = statisticsService;
        this.trafficTotals = trafficTotals;
        this.workerStats = workerStats;
    }

    @GetMapping(path = "/live.json", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> liveSnapshot() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("stats", this.statisticsService.computeStatistics());
        body.put("traffic", this.trafficTotals.snapshot());
        body.put("workerStats", this.workerStats.snapshot());
        // no-store: κάθε αίτημα παίρνει φρέσκα νούμερα, όχι αντίγραφο από την cache του browser
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
