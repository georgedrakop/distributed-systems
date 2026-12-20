package gr.hua.analytics.admin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ρωτά το Kafka ποιοι workers ανήκουν στην ομάδα visitor-workers και ποια partitions έχει ο καθένας.
 * Έτσι το admin δείχνει μια νέα ανάθεση ακόμη κι όταν κανένας επισκέπτης δεν ανανεώνει τη σελίδα.
 */
@Component
public class WorkerAssignments {

    private static final Logger LOG = LoggerFactory.getLogger(WorkerAssignments.class);
    private static final String GROUP = "visitor-workers";

    private final ApplicationEventPublisher updates;
    private final Admin admin;
    private volatile Assignment current = this.empty("Αναμονή για Kafka");

    public WorkerAssignments(Admin admin, ApplicationEventPublisher updates) {
        this.updates = updates;
        this.admin = admin;
    }

    @Scheduled(fixedDelay = 1500)
    public void refresh() {
        try {
            var group = this.admin
                    .describeConsumerGroups(List.of(GROUP))
                    .describedGroups()
                    .get(GROUP)
                    .get(3, TimeUnit.SECONDS);
            var owners = new ArrayList<>(Collections.nCopies(6, "—"));
            var members = new ArrayList<String>();
            for (var member : group.members()) {
                String worker = member.clientId().replaceFirst("-StreamThread-[0-9]+-consumer$", "");
                members.add(worker);
                for (var partition : member.assignment().topicPartitions()) {
                    if ("analytics.events".equals(partition.topic())) {
                        owners.set(partition.partition(), worker);
                    }
                }
            }
            Collections.sort(members);
            this.publish(new Assignment(group.state().toString(), List.copyOf(owners), List.copyOf(members)));
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof GroupIdNotFoundException) {
                this.publish(this.empty("Χωρίς workers"));
            } else {
                this.publish(this.empty("Kafka μη διαθέσιμο"));
            }
        } catch (TimeoutException timeout) {
            this.publish(this.empty("Αναμονή για Kafka"));
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    public Assignment current() {
        return this.current;
    }

    private void publish(Assignment next) {
        if (!next.equals(this.current)) {
            LOG.info(
                    "group_assignment group={} state={} owners={} members={}",
                    GROUP,
                    next.state(),
                    next.owners(),
                    next.members());
            this.current = next;
            this.updates.publishEvent(DashboardChanged.INSTANCE);
        }
    }

    private Assignment empty(String status) {
        return new Assignment(status, Collections.nCopies(6, "—"), List.of());
    }

    /** Η κατάσταση της ομάδας και τα μέλη της. Η θέση στη λίστα owners είναι ο αριθμός του partition. */
    public record Assignment(String state, List<String> owners, List<String> members) {}
}
