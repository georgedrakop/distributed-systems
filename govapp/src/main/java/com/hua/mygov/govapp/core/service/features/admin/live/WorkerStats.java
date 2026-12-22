package com.hua.mygov.govapp.core.service.features.admin.live;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Τα τελευταία στατιστικά που δημοσίευσε ο stats-worker στο topic {@code govapp.stats}.
 * Ο worker τα υπολογίζει από τα γεγονότα του Kafka, όχι από τη βάση του govapp, οπότε μπορεί για λίγο
 * να διαφέρουν από τα στατιστικά της βάσης (eventual consistency).
 */
@Component
public class WorkerStats {

    /** Ένα τμήμα, όπως το μετρά ο worker. */
    public record Department(Long departmentId, String departmentName, long pending, long approved,
                             long rejected, long overdue) {
    }

    /** Το μήνυμα του worker. */
    public record Snapshot(
            String worker,
            Instant computedAt,
            String lastEventId,
            String lastEventType,
            String lastCorrelationId,
            long processedEvents,
            long duplicatesIgnored,
            Map<String, Long> applicationsByStatus,
            long overdueTotal,
            Double averageDecisionHours,
            Map<String, Long> reportsByStatus,
            List<Department> byDepartment) {
    }

    private final AtomicReference<Snapshot> latest = new AtomicReference<>();

    /** Κρατά το νεότερο: τα μηνύματα δύο workers μπορεί να φτάσουν με αντίστροφη σειρά. */
    public void update(Snapshot snapshot) {
        latest.accumulateAndGet(snapshot, (current, next) ->
                current == null || next.computedAt() == null || current.computedAt() == null
                        || !next.computedAt().isBefore(current.computedAt()) ? next : current);
    }

    /** Τα τελευταία στατιστικά, ή {@code null} αν ο worker δεν έχει στείλει ακόμα τίποτα. */
    public Snapshot snapshot() {
        return latest.get();
    }
}
