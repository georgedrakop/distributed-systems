package gr.hua.analytics.admin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Συνθέτει την εικόνα του πίνακα από δύο ροές του Kafka. Οι παραλαβές του API φαίνονται αμέσως
 * μόλις τις διαβάσει το admin, ακόμη κι αν οι workers δεν τις έχουν μετρήσει.
 */
@Component
public class DashboardHistory {

    private final ApplicationEventPublisher updates;
    private final ObjectMapper json;
    private final Map<String, CountedView> visitors = new TreeMap<>();
    private final Map<String, Long> workerTotals = new TreeMap<>();
    private final Map<Integer, Long> lastCountOffsets = new HashMap<>();
    private final List<Arrival> arrivals = new ArrayList<>();

    public DashboardHistory(ObjectMapper json, ApplicationEventPublisher updates) {
        this.updates = updates;
        this.json = json;
    }

    @KafkaListener(topics = "analytics.events", groupId = "admin-arrivals-${random.uuid}")
    public synchronized void accept(ConsumerRecord<String, String> record) throws JsonProcessingException {
        AcceptedView event = this.json.readValue(record.value(), AcceptedView.class);
        this.arrivals.add(new Arrival(
                event.eventId(),
                record.key(),
                event.replica(),
                record.partition(),
                record.offset(),
                event.acceptedAt()));
        this.arrivals.sort(Comparator.comparing(Arrival::acceptedAt).reversed());
        if (this.arrivals.size() > 25) {
            this.arrivals.remove(this.arrivals.size() - 1);
        }
        this.updates.publishEvent(DashboardChanged.INSTANCE);
    }

    @KafkaListener(topics = "analytics.counts", groupId = "admin-counts-${random.uuid}")
    public synchronized void count(ConsumerRecord<String, String> record) throws JsonProcessingException {
        // Τα offsets συγκρίνονται μόνο μέσα στο ίδιο partition. Έτσι μια επαναπαράδοση
        // δεν αυξάνει δεύτερη φορά το πλήθος των events του worker στον πίνακα.
        long previous = this.lastCountOffsets.getOrDefault(record.partition(), -1L);
        if (record.offset() <= previous) {
            return;
        }
        CountedView count = this.json.readValue(record.value(), CountedView.class);
        this.visitors.put(record.key(), count);
        this.workerTotals.merge(count.worker(), 1L, Long::sum);
        this.lastCountOffsets.put(record.partition(), record.offset());
        this.updates.publishEvent(DashboardChanged.INSTANCE);
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(
                List.copyOf(this.arrivals), List.copyOf(this.visitors.values()), new TreeMap<>(this.workerTotals));
    }

    /** Τα στοιχεία παραλαβής που έγραψε το API στο μήνυμα του Kafka. */
    private record AcceptedView(String eventId, String visitor, String replica, Instant acceptedAt) {}

    /** Μία γραμμή παραλαβής στον πίνακα, μαζί με το partition και το offset της προβολής. */
    public record Arrival(
            String eventId, String visitor, String replica, int partition, long offset, Instant acceptedAt) {}

    /** Το αποτέλεσμα του worker, με το σύνολο προβολών του επισκέπτη μετά την καταμέτρηση. */
    public record CountedView(
            String eventId,
            String visitor,
            String replica,
            String worker,
            int partition,
            long offset,
            long total,
            Instant countedAt) {}

    /** Η εικόνα των παραλαβών και των μετρητών που διαβάζει η προβολή σε μία χρονική στιγμή. */
    public record Snapshot(List<Arrival> arrivals, List<CountedView> visitors, Map<String, Long> workerTotals) {}
}
