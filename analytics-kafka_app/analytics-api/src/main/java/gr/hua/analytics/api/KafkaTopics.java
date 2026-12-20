package gr.hua.analytics.api;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Δηλώνει τα δύο topics του Kafka και τον αριθμό των partitions τους. Το analytics.events δέχεται
 * κάθε νέα προβολή και το analytics.counts το ενημερωμένο σύνολο του επισκέπτη.
 */
@Configuration
public class KafkaTopics {

    public static final String EVENTS = "analytics.events";
    public static final String COUNTS = "analytics.counts";
    public static final int PARTITIONS = 6;

    @Bean
    NewTopic pageViews() {
        return TopicBuilder.name(EVENTS).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic visitorCounts() {
        // Στην εκκίνηση το admin ξαναδιαβάζει το ιστορικό για να ανασυνθέσει και τα σύνολα ανά worker.
        return TopicBuilder.name(COUNTS)
                .partitions(PARTITIONS)
                .replicas(1)
                .config("retention.ms", "-1")
                .build();
    }
}
