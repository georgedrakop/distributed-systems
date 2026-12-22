package com.hua.mygov.govapp.core.service.features.admin.live;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Τα σύνολα της κίνησης στο site, όπως τα μετρούν οι workers του analytics-kafka_app
 * (topic {@code analytics.counts}). Μόνο αποθήκευση στη μνήμη και σύνοψη· δεν συνδέεται με τον Kafka.
 * <p>
 * Κάθε μήνυμα του {@code analytics.counts} λέει «ο επισκέπτης Χ έχει πλέον Ν προβολές».
 * Κρατάμε το τελευταίο σύνολο ανά επισκέπτη και από αυτά βγάζουμε επισκέπτες, προβολές, top 10 και ανά worker.
 */
@Component
public class TrafficTotals {

    /** Ένα μήνυμα του analytics.counts, με τα πεδία που γράφει ο worker. */
    public record CountedView(String eventId, String visitor, String replica, String worker,
                              int partition, long offset, long total, Instant countedAt) {
    }

    /** Ένας επισκέπτης στη λίστα με τους συχνότερους. */
    public record TopVisitor(String visitor, long total) {
    }

    /** Η σύνοψη της κίνησης. */
    public record Traffic(int visitors, long views, Instant lastViewAt,
                          List<TopVisitor> top, Map<String, Long> workers) {
    }

    private static final int TOP = 10;

    private final Map<String, CountedView> visitors = new ConcurrentHashMap<>();

    /** Κρατά το μεγαλύτερο σύνολο ανά επισκέπτη: ένα καθυστερημένο μήνυμα δεν μπορεί να μειώσει τον μετρητή. */
    public void update(CountedView view) {
        if (view == null || view.visitor() == null) {
            return;
        }
        visitors.merge(view.visitor(), view, (old, neu) -> neu.total() >= old.total() ? neu : old);
    }

    public Traffic snapshot() {
        List<CountedView> all = List.copyOf(visitors.values());
        long views = all.stream().mapToLong(CountedView::total).sum();
        Instant last = all.stream()
                .map(CountedView::countedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        List<TopVisitor> top = all.stream()
                .sorted(Comparator.comparingLong(CountedView::total).reversed()
                        .thenComparing(CountedView::visitor))
                .limit(TOP)
                .map(v -> new TopVisitor(v.visitor(), v.total()))
                .toList();
        Map<String, Long> byWorker = new TreeMap<>();
        for (CountedView v : all) {
            byWorker.merge(v.worker() == null ? "-" : v.worker(), v.total(), Long::sum);
        }
        return new Traffic(all.size(), views, last, top, new LinkedHashMap<>(byWorker));
    }
}
