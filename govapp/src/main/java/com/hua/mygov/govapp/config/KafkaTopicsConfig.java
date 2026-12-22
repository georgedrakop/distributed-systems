package com.hua.mygov.govapp.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Τα topics που χρησιμοποιεί το govapp. Ο broker του analytics-kafka_app έχει {@code auto.create.topics.enable=false},
 * οπότε τα δηλώνουμε εδώ και το Spring τα δημιουργεί στην εκκίνηση, αν δεν υπάρχουν. Ο stats-worker δηλώνει τα ίδια
 * με τις ίδιες ρυθμίσεις, ώστε να μη μετράει ποιος ξεκινά πρώτος.
 * <ul>
 *   <li>{@code govapp.changes}: τα επιχειρηματικά γεγονότα. 3 partitions με κλειδί το τμήμα (τα γεγονότα ενός τμήματος
 *       μένουν με τη σειρά τους). Διάρκεια ζωής 7 ημέρες: τόσο πίσω μπορεί να ξαναδιαβάσει ένας consumer.</li>
 *   <li>{@code govapp.stats}: τα στατιστικά του stats-worker. 1 partition, compact: κρατά το τελευταίο μήνυμα.</li>
 * </ul>
 */
@Configuration
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaTopicsConfig {

    static final long SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000;

    @Bean
    NewTopic govappChanges(@Value("${app.live.topic}") String topic) {
        return TopicBuilder.name(topic)
                .partitions(3)
                .replicas(1)
                .config("retention.ms", String.valueOf(SEVEN_DAYS_MS))
                .build();
    }

    @Bean
    NewTopic govappStats(@Value("${app.live.stats-topic:govapp.stats}") String topic) {
        return TopicBuilder.name(topic)
                .partitions(1)
                .replicas(1)
                .compact()
                .build();
    }
}
