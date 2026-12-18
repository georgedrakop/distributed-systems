package com.hua.mygov.govapp.core.service.features.request;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * ΠΑ-06 / BR-01: αριθμός πρωτοκόλλου MCG-ΕΕΕΕ-ΝΝΝΝΝΝ.
 * Ο αύξων αριθμός προέρχεται από sequence της βάσης (schema.sql: application_protocol_seq), οπότε
 * δύο instances της εφαρμογής δεν παίρνουν ποτέ τον ίδιο αριθμό. Την τελική εγγύηση δίνει το
 * UNIQUE constraint uq_application_protocol· σε σύγκρουση το RequestService ξαναδοκιμάζει.
 */
@Component
public class ProtocolNumberGenerator {

    static final String SEQUENCE = "application_protocol_seq";

    @PersistenceContext
    private EntityManager entityManager;

    private final Clock clock;

    public ProtocolNumberGenerator(Clock clock) {
        this.clock = clock;
    }

    public String next() {
        Number value = (Number) entityManager
                .createNativeQuery("select nextval('" + SEQUENCE + "')")
                .getSingleResult();
        return format(LocalDate.now(clock).getYear(), value.longValue());
    }

    static String format(int year, long sequenceValue) {
        // modulo 1.000.000 ώστε να χωράει πάντα σε 6 ψηφία
        return String.format("MCG-%d-%06d", year, sequenceValue % 1_000_000L);
    }
}
