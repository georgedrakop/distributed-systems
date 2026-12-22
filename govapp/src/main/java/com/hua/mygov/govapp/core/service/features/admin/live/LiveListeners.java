package com.hua.mygov.govapp.core.service.features.admin.live;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.hua.mygov.govapp.core.service.features.admin.live.TrafficTotals.CountedView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumers: διαβάζουν από τον Kafka και ενημερώνουν το κανάλι {@link AdminLiveSocket}.
 * <ul>
 *   <li>{@code govapp.changes}: κάτι άλλαξε σε αιτήματα ή αναφορές (σε αυτό ή σε άλλο instance του govapp).
 *       Ξαναϋπολογίζονται τα στατιστικά από τη βάση και στέλνονται στους admins.</li>
 *   <li>{@code analytics.counts}: νέο σύνολο προβολών ενός επισκέπτη, από τους workers του analytics-kafka_app.</li>
 * </ul>
 * Κάθε instance του govapp έχει δικό του consumer group ({@code ${random.uuid}}), ώστε να παίρνει ΟΛΑ τα μηνύματα:
 * ο admin μπορεί να είναι συνδεδεμένος σε άλλο instance από εκείνο που έκανε την αλλαγή.
 */
@Component
@ConditionalOnProperty(name = "app.live.enabled", havingValue = "true", matchIfMissing = true)
public class LiveListeners {

    private static final Logger LOG = LoggerFactory.getLogger(LiveListeners.class);

    private final AdminLiveSocket socket;
    private final TrafficTotals traffic;
    private final ObjectReader countedViews;

    public LiveListeners(AdminLiveSocket socket, TrafficTotals traffic, ObjectMapper json) {
        this.socket = socket;
        this.traffic = traffic;
        // Ανεκτικό σε πεδία που μπορεί να προσθέσει αργότερα ο worker.
        this.countedViews = json.readerFor(CountedView.class)
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** latest: μόνο οι αλλαγές από τώρα και πέρα· την τρέχουσα εικόνα τη δίνει η βάση. */
    @KafkaListener(topics = "${app.live.topic}",
            groupId = "govapp-live-${random.uuid}",
            properties = "auto.offset.reset=latest")
    public void onChange(String what) {
        socket.statsChanged();
    }

    /** earliest: στην εκκίνηση ξαναδιαβάζει όλο το topic (κρατιέται για πάντα) και ξαναχτίζει τα σύνολα. */
    @KafkaListener(topics = "${app.live.traffic-topic:analytics.counts}",
            groupId = "govapp-traffic-${random.uuid}",
            properties = "auto.offset.reset=earliest")
    public void onCount(String value) {
        try {
            traffic.update(countedViews.readValue(value));
            socket.trafficChanged();
        } catch (Exception e) {
            LOG.warn("Αγνοήθηκε μήνυμα του analytics.counts: {}", e.getMessage());
        }
    }
}
