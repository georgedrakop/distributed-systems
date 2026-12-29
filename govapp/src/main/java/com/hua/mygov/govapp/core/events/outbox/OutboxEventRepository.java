package com.hua.mygov.govapp.core.events.outbox;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    // Χωρίς φίλτρο στο next_attempt_at: το relay σταματά στην πρώτη γραμμή
    // που δεν είναι ακόμα due, για να μη χαλάει η σειρά.
    @Query(value = """
            SELECT * FROM outbox_event
            WHERE status = 'PENDING'
            ORDER BY id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockPending(@Param("limit") int limit);

    @Modifying
    @Query("delete from OutboxEvent e where e.status = :status and e.sentAt < :before")
    int deleteOlderThan(@Param("status") OutboxEvent.Status status, @Param("before") Instant before);
}
