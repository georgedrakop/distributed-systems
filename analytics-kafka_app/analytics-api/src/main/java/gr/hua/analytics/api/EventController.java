package gr.hua.analytics.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Ελέγχει το αίτημα καταγραφής και το cookie και στέλνει την προβολή στο Kafka με κλειδί το visitor ID.
 * Το HTTP 202 σημαίνει ότι το Kafka επιβεβαίωσε την εγγραφή. Η καταμέτρηση ακολουθεί στον worker.
 */
@RestController
public class EventController {

    private static final Logger LOG = LoggerFactory.getLogger(EventController.class);

    private final VisitorNames names;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String replica;

    public EventController(
            VisitorNames names,
            KafkaTemplate<String, String> kafka,
            ObjectMapper json,
            @Value("${instance.name}") String replica) {
        this.names = names;
        this.kafka = kafka;
        this.json = json;
        this.replica = replica;
    }

    @PostMapping(path = "/events", consumes = "application/json")
    public CompletableFuture<ResponseEntity<Void>> accept(
            @CookieValue("visitorId") String cookie, @Valid @RequestBody PageView request)
            throws JsonProcessingException {
        String visitor = this.names
                .read(cookie)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid visitor cookie"));
        String eventId = UUID.randomUUID().toString();
        var event = new AcceptedView(eventId, visitor, this.replica, Instant.now());
        String value = this.json.writeValueAsString(event);

        return this.kafka.send(KafkaTopics.EVENTS, visitor, value).handle((result, failure) -> {
            if (failure != null) {
                LOG.warn("publish_failed replica={} event={}", this.replica, eventId, failure);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kafka unavailable");
            }
            var record = result.getRecordMetadata();
            LOG.info(
                    "accepted replica={} event={} visitor={} partition={} offset={}",
                    this.replica,
                    eventId,
                    visitor,
                    record.partition(),
                    record.offset());
            return ResponseEntity.accepted().<Void>build();
        });
    }

    @ExceptionHandler({org.springframework.kafka.KafkaException.class, org.apache.kafka.common.KafkaException.class})
    public ResponseEntity<Void> publishUnavailable(RuntimeException failure) {
        LOG.warn("publish_unavailable replica={}", this.replica, failure);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }

    /** Το σώμα του POST από τον browser. Το visitor ID διαβάζεται χωριστά από το cookie. */
    public record PageView(@NotNull @Pattern(regexp = "page_view") String type) {}

    /** Η προβολή όπως δημοσιεύεται στο Kafka, μαζί με το replica που την παρέλαβε. */
    private record AcceptedView(String eventId, String visitor, String replica, Instant acceptedAt) {}
}
