package gr.hua.analytics.worker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.apache.kafka.streams.errors.StreamsException;
import org.apache.kafka.streams.processor.api.FixedKeyProcessor;
import org.apache.kafka.streams.processor.api.FixedKeyProcessorContext;
import org.apache.kafka.streams.processor.api.FixedKeyRecord;
import org.apache.kafka.streams.state.KeyValueStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Αυξάνει τον μετρητή του επισκέπτη για κάθε προβολή που διαβάζει και προωθεί το νέο σύνολο,
 * μαζί με τον worker και τη θέση του αρχικού event στο Kafka.
 */
public class ViewCounter implements FixedKeyProcessor<String, String, String> {

    private static final Logger LOG = LoggerFactory.getLogger(ViewCounter.class);

    private final String worker;
    private final ObjectMapper json;
    private FixedKeyProcessorContext<String, String> context;
    private KeyValueStore<String, Long> counts;

    public ViewCounter(String worker, ObjectMapper json) {
        this.worker = worker;
        this.json = json;
    }

    @Override
    public void init(FixedKeyProcessorContext<String, String> context) {
        this.context = context;
        this.counts = context.getStateStore(ViewTopology.STORE);
        LOG.info(
                "task_open worker={} partition={}",
                this.worker,
                this.context.taskId().partition());
    }

    @Override
    public void process(FixedKeyRecord<String, String> record) {
        var source = this.context.recordMetadata().orElseThrow();
        try {
            var event = this.json.readValue(record.value(), AcceptedView.class);
            String visitor = record.key();
            Long previous = this.counts.get(visitor);
            long total = previous == null ? 1L : previous + 1L;
            this.counts.put(visitor, total);

            var result = new CountedView(
                    event.eventId(),
                    visitor,
                    event.replica(),
                    this.worker,
                    source.partition(),
                    source.offset(),
                    total,
                    Instant.now());
            this.context.forward(record.withValue(this.json.writeValueAsString(result)));

            LOG.info(
                    "consumed worker={} event={} visitor={} partition={} offset={} views={}",
                    this.worker,
                    event.eventId(),
                    visitor,
                    source.partition(),
                    source.offset(),
                    total);
        } catch (JsonProcessingException failure) {
            throw new StreamsException(
                    "Invalid analytics event at " + source.partition() + "/" + source.offset(), failure);
        }
    }

    @Override
    public void close() {
        LOG.info(
                "task_close worker={} partition={}",
                this.worker,
                this.context.taskId().partition());
    }

    /** Τα στοιχεία της προβολής που διαβάζει ο worker από το analytics.events. */
    private record AcceptedView(String eventId, String visitor, String replica, Instant acceptedAt) {}

    /** Το νέο σύνολο του επισκέπτη και τα στοιχεία που το συνδέουν με την αρχική προβολή. */
    private record CountedView(
            String eventId,
            String visitor,
            String replica,
            String worker,
            int partition,
            long offset,
            long total,
            Instant countedAt) {}
}
