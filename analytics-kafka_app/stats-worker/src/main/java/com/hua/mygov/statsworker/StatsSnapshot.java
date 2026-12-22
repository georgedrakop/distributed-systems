package com.hua.mygov.statsworker;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Τα στατιστικά που δημοσιεύει ο worker στο topic {@code govapp.stats} μετά από κάθε γεγονός.
 * Ίδια ονόματα πεδίων με τα στατιστικά του govapp, ώστε η σελίδα του admin να τα συγκρίνει.
 */
public record StatsSnapshot(
        String worker,
        Instant computedAt,
        String lastEventId,
        String lastEventType,
        String lastCorrelationId,
        long processedEvents,
        long duplicatesIgnored,
        Map<String, Long> applicationsByStatus,
        long overdueTotal,
        Double averageDecisionHours,
        Map<String, Long> reportsByStatus,
        List<DepartmentRow> byDepartment) {

    public record DepartmentRow(
            Long departmentId, String departmentName, long pending, long approved, long rejected, long overdue) {}
}
