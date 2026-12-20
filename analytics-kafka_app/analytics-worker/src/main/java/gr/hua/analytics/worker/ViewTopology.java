package gr.hua.analytics.worker;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.state.Stores;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;

/**
 * Ορίζει τη διαδρομή μιας προβολής μέσα στον worker, από το analytics.events στον μετρητή
 * και από εκεί στο analytics.counts. Συνδέει τον μετρητή με τον χώρο αποθήκευσης του Kafka Streams.
 */
@Configuration
@EnableKafkaStreams
public class ViewTopology {

    static final String STORE = "views-per-visitor";
    private static final Logger LOG = LoggerFactory.getLogger(ViewTopology.class);

    @Bean
    KStream<String, String> pageViews(
            StreamsBuilder builder, ObjectMapper json, @Value("${worker.name}") String worker) {
        var strings = Serdes.String();
        // Αν το partition αλλάξει worker, το Kafka Streams μπορεί να επαναφέρει
        // τους μετρητές του από το changelog και να συνεχίσει από το προηγούμενο σύνολο.
        var counts = Stores.keyValueStoreBuilder(Stores.persistentKeyValueStore(STORE), strings, Serdes.Long());
        builder.addStateStore(counts);

        KStream<String, String> events = builder.stream("analytics.events", Consumed.with(strings, strings));
        events.processValues(() -> new ViewCounter(worker, json), STORE)
                .to("analytics.counts", Produced.with(strings, strings));
        return events;
    }

    @Bean
    StreamsBuilderFactoryBeanConfigurer streamLifecycle(@Value("${worker.name}") String worker) {
        return factory -> {
            factory.setStateListener((current, previous) ->
                    LOG.info("streams_state worker={} from={} to={}", worker, previous, current));
        };
    }
}
