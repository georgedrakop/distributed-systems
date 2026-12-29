package com.hua.mygov.govapp.core.events.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hua.mygov.govapp.core.events.BusinessEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Γράφει κάθε BusinessEvent στο outbox,
 * στην ίδια συναλλαγή με την αλλαγή.
 */
@Component
@ConditionalOnProperty(
        name = "app.live.enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final ObjectMapper json;

    public OutboxWriter(
            OutboxEventRepository repository,
            ObjectMapper json) {
        this.repository = repository;
        this.json = json;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void write(BusinessEvent event) {
        String payload;

        try {
            payload = json.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "Σειριοποίηση " + event.type(),
                    e
            );
        }

        repository.save(
                new OutboxEvent(
                        event.eventId(),
                        event.type(),
                        event.key(),
                        payload
                )
        );
    }
}
