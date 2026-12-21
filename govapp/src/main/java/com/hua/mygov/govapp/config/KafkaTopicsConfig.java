package com.hua.mygov.govapp.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Το topic {@code govapp.changes}. Ο broker του analytics-kafka_app έχει {@code auto.create.topics.enable=false},
 * οπότε το δηλώνουμε εδώ και το δημιουργεί το Spring στην εκκίνηση, αν δεν υπάρχει.
 * <ul>
 *   <li>3 partitions, με κλειδί το τμήμα: τα γεγονότα ενός τμήματος μένουν με τη σειρά τους.</li>
 *   <li>Διάρκεια ζωής 1 ημέρα: τα μηνύματα είναι μόνο ειδοποιήσεις «άλλαξε κάτι»· τα δεδομένα είναι στη βάση.</li>
 * </ul>
 */
@Configuration
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaTopicsConfig {

    @Bean
    NewTopic govappChanges(@Value("${app.live.topic}") String topic) {
        return TopicBuilder.name(topic)
                .partitions(3)
                .replicas(1)
                .config("retention.ms", String.valueOf(24 * 60 * 60 * 1000L))
                .build();
    }
}
