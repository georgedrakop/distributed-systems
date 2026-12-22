package com.hua.mygov.statsworker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Ο έλεγχος σχήματος: τι δέχεται ο worker και τι στέλνει κατευθείαν στο DLT. */
class EventParserTest {

    EventParser parser = new EventParser(new ObjectMapper().registerModule(new JavaTimeModule()));

    @Test
    void validStatusChange_isParsed_andUnknownFieldsIgnored() {
        WorkerEvent e = parser.parse("""
                {"schemaVersion":1,"eventId":"e-1","type":"APPLICATION_STATUS_CHANGED",
                 "occurredAt":"2026-12-22T10:00:00Z","correlationId":"c-1","departmentId":3,
                 "departmentName":"Πολεοδομία","entityId":42,"fromStatus":"PENDING","toStatus":"APPROVED",
                 "overdue":false,"submittedAt":"2026-12-20T10:00:00Z","decidedAt":"2026-12-22T10:00:00Z",
                 "newField":"αγνοείται"}
                """);

        assertThat(e.eventId()).isEqualTo("e-1");
        assertThat(e.entityId()).isEqualTo(42L);
        assertThat(e.toStatus()).isEqualTo("APPROVED");
        assertThat(e.occurredAt()).isEqualTo(Instant.parse("2026-12-22T10:00:00Z"));
    }

    @Test
    void snapshot_isParsed() {
        WorkerEvent e = parser.parse("""
                {"schemaVersion":1,"eventId":"s-1","type":"DEPARTMENT_SNAPSHOT","occurredAt":"2026-12-22T10:00:00Z",
                 "departmentId":3,"applications":[{"id":1,"status":"PENDING","overdue":true}],
                 "reports":[{"id":7,"status":"SUBMITTED"}]}
                """);

        assertThat(e.applications()).singleElement().satisfies(a -> assertThat(a.overdue()).isTrue());
        assertThat(e.reports()).hasSize(1);
    }

    @Test
    void oldTextMessage_isInvalid() {
        assertThatThrownBy(() -> parser.parse("application.APPROVED")).isInstanceOf(InvalidEventException.class);
    }

    @Test
    void unknownVersion_isInvalid() {
        assertThatThrownBy(() -> parser.parse("""
                        {"schemaVersion":2,"eventId":"e","type":"APPLICATION_OVERDUE","occurredAt":"2026-12-22T10:00:00Z",
                         "entityId":1}
                        """))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("έκδοση");
    }

    @Test
    void unknownType_isInvalid() {
        assertThatThrownBy(() -> parser.parse("""
                        {"schemaVersion":1,"eventId":"e","type":"SOMETHING","occurredAt":"2026-12-22T10:00:00Z"}
                        """))
                .isInstanceOf(InvalidEventException.class);
    }

    @Test
    void missingEventId_orInvalidStatus_isInvalid() {
        assertThatThrownBy(() -> parser.parse("""
                        {"schemaVersion":1,"type":"APPLICATION_OVERDUE","occurredAt":"2026-12-22T10:00:00Z","entityId":1}
                        """))
                .isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> parser.parse("""
                        {"schemaVersion":1,"eventId":"e","type":"APPLICATION_STATUS_CHANGED",
                         "occurredAt":"2026-12-22T10:00:00Z","entityId":1,"toStatus":"DONE"}
                        """))
                .isInstanceOf(InvalidEventException.class);
    }
}
