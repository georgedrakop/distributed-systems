package com.hua.mygov.govapp.core.service.features.admin.live;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hua.mygov.govapp.core.service.features.admin.StatisticsService;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Κανάλι WebSocket {@code /admin/live} προς τους admins. Ο server στέλνει JSON:
 * <pre>
 * {"type":"stats",   "data":{...Statistics...}}
 * {"type":"traffic", "data":{...TrafficTotals.Traffic...}}
 * {"type":"workerStats", "data":{...WorkerStats.Snapshot...}}
 * </pre>
 * και ο browser μπορεί να στείλει {@code {"type":"refresh"}} για να πάρει αμέσως τρέχουσα εικόνα.
 * <ul>
 *   <li>Μόλις συνδεθεί ένας admin: πλήρης εικόνα (στατιστικά από τη βάση + κίνηση).</li>
 *   <li>{@link #statsChanged()} / {@link #trafficChanged()} / {@link #workerStatsChanged()}: νέα εικόνα σε όλους.
 *       Πολλές κλήσεις μαζί συγχωνεύονται σε μία αποστολή (και ένα ερώτημα στη βάση).</li>
 *   <li>Κάθε {@code app.live.db-refresh} (60 s): στατιστικά από τη βάση, ως δίχτυ ασφαλείας.</li>
 * </ul>
 */
@Component
public class AdminLiveSocket extends TextWebSocketHandler {

    private static final Logger LOG = LoggerFactory.getLogger(AdminLiveSocket.class);

    /** Χρόνος και μέγεθος που ανέχεται ένας αργός browser πριν κλείσει η σύνδεσή του. */
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int BUFFER_LIMIT_BYTES = 512 * 1024;

    private final StatisticsService statistics;
    private final TrafficTotals traffic;
    private final WorkerStats workerStats;
    private final ObjectMapper json;

    /** Οι ανοιχτές συνδέσεις: id σύνδεσης → session που δέχεται αποστολές από πολλά threads με ασφάλεια. */
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    /** Ένα thread για όλες τις αποστολές: δεν καθυστερεί τον Kafka ή τα αιτήματα των χρηστών. */
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "admin-live");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean statsQueued = new AtomicBoolean();
    private final AtomicBoolean trafficQueued = new AtomicBoolean();
    private final AtomicBoolean workerStatsQueued = new AtomicBoolean();

    public AdminLiveSocket(StatisticsService statistics, TrafficTotals traffic, WorkerStats workerStats,
                           ObjectMapper json) {
        this.statistics = statistics;
        this.traffic = traffic;
        this.workerStats = workerStats;
        this.json = json;
    }

    // ------------------------------------------------------------------ σύνδεση browser

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        // Το Spring Security ελέγχει ήδη το /admin/** στο handshake. Δεύτερος έλεγχος εδώ για σιγουριά.
        if (!isAdmin(session.getPrincipal())) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        var safe = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
        sessions.put(session.getId(), safe);
        sender.execute(() -> sendSnapshot(safe));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String type;
        try {
            type = json.readTree(message.getPayload()).path("type").asText("");
        } catch (JsonProcessingException e) {
            return; // άγνωστο μήνυμα: αγνοείται
        }
        WebSocketSession safe = sessions.get(session.getId());
        if ("refresh".equals(type) && safe != null) {
            sender.execute(() -> sendSnapshot(safe));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        sessions.remove(session.getId());
    }

    // ------------------------------------------------------------------ αποστολή

    /** Ξαναϋπολογίζει τα στατιστικά από τη βάση και τα στέλνει σε όλους τους συνδεδεμένους admins. */
    public void statsChanged() {
        if (sessions.isEmpty() || !statsQueued.compareAndSet(false, true)) {
            return;
        }
        sender.execute(() -> {
            statsQueued.set(false);
            broadcast("stats", statistics.computeStatistics());
        });
    }

    /** Στέλνει τα τρέχοντα σύνολα κίνησης σε όλους τους συνδεδεμένους admins. */
    public void trafficChanged() {
        if (sessions.isEmpty() || !trafficQueued.compareAndSet(false, true)) {
            return;
        }
        sender.execute(() -> {
            trafficQueued.set(false);
            broadcast("traffic", traffic.snapshot());
        });
    }

    /** Στέλνει τα τελευταία στατιστικά του stats-worker σε όλους τους συνδεδεμένους admins. */
    public void workerStatsChanged() {
        if (sessions.isEmpty() || !workerStatsQueued.compareAndSet(false, true)) {
            return;
        }
        sender.execute(() -> {
            workerStatsQueued.set(false);
            broadcast("workerStats", workerStats.snapshot());
        });
    }

    /** Δίχτυ ασφαλείας: στατιστικά απευθείας από τη βάση, ακόμα κι αν χαθεί κάποιο γεγονός. */
    @Scheduled(fixedDelayString = "${app.live.db-refresh:60s}", initialDelayString = "${app.live.db-refresh:60s}")
    public void refreshFromDatabase() {
        statsChanged();
    }

    private void sendSnapshot(WebSocketSession session) {
        try {
            send(session, message("stats", statistics.computeStatistics()));
            send(session, message("traffic", traffic.snapshot()));
            WorkerStats.Snapshot fromWorker = workerStats.snapshot();
            if (fromWorker != null) {
                send(session, message("workerStats", fromWorker));
            }
        } catch (RuntimeException e) {
            LOG.warn("Αποτυχία αρχικής εικόνας για τον admin: {}", e.getMessage());
        }
    }

    private void broadcast(String type, Object data) {
        TextMessage text;
        try {
            text = message(type, data);
        } catch (RuntimeException e) {
            LOG.warn("Αποτυχία αποστολής {}: {}", type, e.getMessage());
            return;
        }
        for (WebSocketSession s : sessions.values()) {
            send(s, text);
        }
    }

    private void send(WebSocketSession session, TextMessage text) {
        try {
            if (session.isOpen()) {
                session.sendMessage(text);
            } else {
                sessions.remove(session.getId());
            }
        } catch (IOException | IllegalStateException gone) {
            // ο browser έφυγε ή είναι πολύ αργός: τον αφαιρούμε, θα ξανασυνδεθεί μόνος του
            sessions.remove(session.getId());
        }
    }

    private TextMessage message(String type, Object data) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", type);
        envelope.put("data", data);
        try {
            return new TextMessage(json.writeValueAsString(envelope));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Σειριοποίηση " + type, e);
        }
    }

    private static boolean isAdmin(Principal principal) {
        return principal instanceof Authentication auth
                && auth.isAuthenticated()
                && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    @PreDestroy
    void close() {
        sessions.values().forEach(s -> {
            try {
                s.close(CloseStatus.GOING_AWAY);
            } catch (IOException ignored) {
                // ήδη κλειστό
            }
        });
        sender.shutdownNow();
    }
}
