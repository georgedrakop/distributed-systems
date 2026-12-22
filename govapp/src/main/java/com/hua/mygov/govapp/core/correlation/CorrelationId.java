package com.hua.mygov.govapp.core.correlation;

import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * Το correlation ID ενός αιτήματος: ένα αναγνωριστικό που ακολουθεί μια ενέργεια από το αίτημα HTTP
 * στα logs, στο event του Kafka και στα logs του consumer, ώστε να βρίσκονται όλα με μία αναζήτηση.
 * Κρατιέται στο MDC του SLF4J, άρα εμφανίζεται σε κάθε γραμμή log του ίδιου thread.
 */
public final class CorrelationId {

    /** Όνομα του HTTP header, του Kafka header και του κλειδιού στο MDC. */
    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    /** Δεκτά εισερχόμενα IDs: λατινικά, ψηφία, '-' και '_', έως 64 χαρακτήρες (όχι αλλαγές γραμμής στα logs). */
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private CorrelationId() {
    }

    /** Το ID του τρέχοντος thread, ή νέο αν δεν υπάρχει (π.χ. χρονοπρογραμματισμένη εργασία). */
    public static String currentOrNew() {
        String current = MDC.get(MDC_KEY);
        return current != null ? current : newId();
    }

    /** Το εισερχόμενο ID αν είναι ασφαλές, αλλιώς νέο. */
    public static String acceptOrNew(String incoming) {
        return incoming != null && SAFE.matcher(incoming).matches() ? incoming : newId();
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
