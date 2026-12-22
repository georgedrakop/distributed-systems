package com.hua.mygov.statsworker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/** Μετατρέπει το JSON του Kafka σε {@link WorkerEvent} και ελέγχει ότι ακολουθεί το σχήμα v1. */
@Component
public class EventParser {

    private final ObjectMapper json;

    public EventParser(ObjectMapper json) {
        this.json = json;
    }

    public WorkerEvent parse(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidEventException("Κενό μήνυμα");
        }
        WorkerEvent e;
        try {
            e = json.readValue(value, WorkerEvent.class);
        } catch (JsonProcessingException failure) {
            throw new InvalidEventException("Δεν είναι JSON γεγονός: " + failure.getOriginalMessage(), failure);
        }
        require(e.schemaVersion() == WorkerEvent.SCHEMA_VERSION, "Άγνωστη έκδοση σχήματος " + e.schemaVersion());
        require(e.eventId() != null && !e.eventId().isBlank() && e.eventId().length() <= 64, "Λείπει το eventId");
        require(e.occurredAt() != null, "Λείπει το occurredAt");
        require(e.type() != null, "Λείπει ο τύπος");
        switch (e.type()) {
            case WorkerEvent.APPLICATION_STATUS_CHANGED -> {
                require(e.entityId() != null, "Λείπει το entityId");
                require(WorkerEvent.APPLICATION_STATUSES.contains(e.toStatus()), "Άκυρη κατάσταση " + e.toStatus());
            }
            case WorkerEvent.APPLICATION_OVERDUE -> require(e.entityId() != null, "Λείπει το entityId");
            case WorkerEvent.REPORT_STATUS_CHANGED -> {
                require(e.entityId() != null, "Λείπει το entityId");
                require(WorkerEvent.REPORT_STATUSES.contains(e.toStatus()), "Άκυρη κατάσταση " + e.toStatus());
            }
            case WorkerEvent.DEPARTMENT_SNAPSHOT -> {
                require(e.applications() != null && e.reports() != null, "Λείπουν τα στοιχεία του snapshot");
                for (WorkerEvent.ApplicationState a : e.applications()) {
                    require(a != null && a.id() != null && WorkerEvent.APPLICATION_STATUSES.contains(a.status()),
                            "Άκυρο αίτημα στο snapshot");
                }
                for (WorkerEvent.ReportState r : e.reports()) {
                    require(r != null && r.id() != null && WorkerEvent.REPORT_STATUSES.contains(r.status()),
                            "Άκυρη αναφορά στο snapshot");
                }
            }
            default -> throw new InvalidEventException("Άγνωστος τύπος " + e.type());
        }
        return e;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new InvalidEventException(message);
        }
    }
}
