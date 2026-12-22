package com.hua.mygov.statsworker;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.KafkaHeaders;

/** Ποια μηνύματα του DLT ξαναστέλνονται: μόνο όσα δεν απέτυχαν επειδή ήταν άκυρα. */
class DeadLetterReplayTest {

    @Test
    void invalidEvent_staysInDeadLetterTopic() {
        var record = new ConsumerRecord<>("govapp.changes.DLT", 0, 1L, "3", "application.APPROVED");
        record.headers().add(KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN,
                InvalidEventException.class.getName().getBytes(StandardCharsets.UTF_8));

        assertThat(DeadLetterReplay.isInvalidEvent(record)).isTrue();
    }

    @Test
    void temporaryFailure_isReplayed() {
        var record = new ConsumerRecord<>("govapp.changes.DLT", 0, 2L, "3", "{}");
        record.headers().add(KafkaHeaders.DLT_EXCEPTION_FQCN,
                "org.springframework.dao.DataAccessResourceFailureException".getBytes(StandardCharsets.UTF_8));

        assertThat(DeadLetterReplay.isInvalidEvent(record)).isFalse();
    }
}
