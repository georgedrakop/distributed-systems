package gr.hua.analytics.admin;

import org.apache.kafka.clients.admin.Admin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Διαθέτει στο admin τον Kafka client που διαβάζει την ομάδα των workers
 * και ενεργοποιεί τις περιοδικές εργασίες του πίνακα.
 */
@Configuration
@EnableScheduling
public class DashboardConfig {

    @Bean(destroyMethod = "close")
    Admin groupAdmin(KafkaAdmin kafkaAdmin) {
        return Admin.create(kafkaAdmin.getConfigurationProperties());
    }
}
