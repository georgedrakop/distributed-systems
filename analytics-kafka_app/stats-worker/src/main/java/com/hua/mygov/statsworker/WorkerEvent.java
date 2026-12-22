package com.hua.mygov.statsworker;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Ένα γεγονός του topic {@code govapp.changes}, όπως το γράφει το govapp (σχήμα v1). Ο worker διαβάζει μόνο ό,τι
 * χρειάζεται· άγνωστα πεδία αγνοούνται, ώστε το govapp να μπορεί να προσθέσει πεδία χωρίς να σπάσει ο worker.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkerEvent(
        int schemaVersion,
        String eventId,
        String type,
        Instant occurredAt,
        String correlationId,
        Long departmentId,
        String departmentName,
        Long entityId,
        String fromStatus,
        String toStatus,
        Boolean overdue,
        Instant submittedAt,
        Instant decidedAt,
        List<ApplicationState> applications,
        List<ReportState> reports) {

    public static final int SCHEMA_VERSION = 1;

    public static final String APPLICATION_STATUS_CHANGED = "APPLICATION_STATUS_CHANGED";
    public static final String APPLICATION_OVERDUE = "APPLICATION_OVERDUE";
    public static final String REPORT_STATUS_CHANGED = "REPORT_STATUS_CHANGED";
    public static final String DEPARTMENT_SNAPSHOT = "DEPARTMENT_SNAPSHOT";

    public static final Set<String> APPLICATION_STATUSES = Set.of("PENDING", "APPROVED", "REJECTED");
    public static final Set<String> REPORT_STATUSES = Set.of("SUBMITTED", "RESOLVED", "REJECTED");

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApplicationState(Long id, String status, boolean overdue, Instant submittedAt, Instant decidedAt) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportState(Long id, String status) {}
}
