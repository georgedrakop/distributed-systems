package gr.hua.analytics.admin;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Παρακολουθεί μέσω Eureka ποια instances του analytics API είναι διαθέσιμα
 * και ειδοποιεί τον πίνακα όταν αλλάξει η λίστα.
 */
@Component
public class RegisteredReplicas {

    private static final Logger LOG = LoggerFactory.getLogger(RegisteredReplicas.class);

    private final DiscoveryClient discovery;
    private final ApplicationEventPublisher events;
    private volatile List<String> instances = List.of();

    public RegisteredReplicas(DiscoveryClient discovery, ApplicationEventPublisher events) {
        this.discovery = discovery;
        this.events = events;
    }

    @Scheduled(fixedDelay = 2000)
    public void refresh() {
        List<String> discovered = this.discovery.getInstances("analytics-api").stream()
                .map(instance -> instance.getInstanceId())
                .sorted()
                .toList();
        if (!discovered.equals(this.instances)) {
            this.instances = discovered;
            LOG.info("api_instances {}", discovered);
            this.events.publishEvent(DashboardChanged.INSTANCE);
        }
    }

    public List<String> current() {
        return this.instances;
    }
}
