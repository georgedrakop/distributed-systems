package com.hua.mygov.statsworker;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Η βάση του worker (schema {@code stats}). Κάθε γεγονός εφαρμόζεται σε ΜΙΑ συναλλαγή μαζί με την εγγραφή του
 * στο {@code processed_event}: ή γράφονται και τα δύο ή τίποτα.
 */
@Repository
public class StatsStore {

    private static final String UPSERT_APPLICATION = """
            INSERT INTO stats.application_state AS s
                (application_id, department_id, status, overdue, submitted_at, decided_at, updated_at)
            VALUES (?, CAST(? AS BIGINT), ?, ?, CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ))
            ON CONFLICT (application_id) DO UPDATE SET
                department_id = EXCLUDED.department_id,
                status = EXCLUDED.status,
                overdue = EXCLUDED.overdue,
                submitted_at = EXCLUDED.submitted_at,
                decided_at = EXCLUDED.decided_at,
                updated_at = EXCLUDED.updated_at
            WHERE s.updated_at <= EXCLUDED.updated_at
            """;

    private static final String UPSERT_REPORT = """
            INSERT INTO stats.report_state AS s (report_id, department_id, status, updated_at)
            VALUES (?, CAST(? AS BIGINT), ?, CAST(? AS TIMESTAMPTZ))
            ON CONFLICT (report_id) DO UPDATE SET
                department_id = EXCLUDED.department_id,
                status = EXCLUDED.status,
                updated_at = EXCLUDED.updated_at
            WHERE s.updated_at <= EXCLUDED.updated_at
            """;

    private final JdbcTemplate jdbc;

    public StatsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Εφαρμόζει ένα γεγονός.
     *
     * @return {@code false} αν το eventId έχει ήδη εφαρμοστεί (διπλή παράδοση): τότε δεν αλλάζει τίποτα
     */
    @Transactional
    public boolean apply(WorkerEvent e, String worker, int partition, long offset) {
        int fresh = jdbc.update(
                """
                INSERT INTO stats.processed_event (event_id, event_type, kafka_partition, kafka_offset, worker)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (event_id) DO NOTHING
                """,
                e.eventId(), e.type(), partition, offset, worker);
        if (fresh == 0) {
            jdbc.update("UPDATE stats.counter SET value = value + 1 WHERE name = 'duplicates'");
            return false;
        }
        rememberDepartment(e.departmentId(), e.departmentName());
        switch (e.type()) {
            case WorkerEvent.APPLICATION_STATUS_CHANGED -> jdbc.update(UPSERT_APPLICATION,
                    e.entityId(), e.departmentId(), e.toStatus(), Boolean.TRUE.equals(e.overdue()),
                    ts(e.submittedAt()), ts(e.decidedAt()), ts(e.occurredAt()));
            // Μόνο ό,τι ο worker βλέπει ακόμα σε εκκρεμότητα: ένα αίτημα που αποφασίστηκε στο μεταξύ δεν σημειώνεται.
            case WorkerEvent.APPLICATION_OVERDUE -> jdbc.update(
                    "UPDATE stats.application_state SET overdue = TRUE WHERE application_id = ? AND status = 'PENDING'",
                    e.entityId());
            case WorkerEvent.REPORT_STATUS_CHANGED -> jdbc.update(UPSERT_REPORT,
                    e.entityId(), e.departmentId(), e.toStatus(), ts(e.occurredAt()));
            case WorkerEvent.DEPARTMENT_SNAPSHOT -> replaceDepartment(e);
            default -> throw new InvalidEventException("Άγνωστος τύπος " + e.type());
        }
        return true;
    }

    /**
     * Η εικόνα ενός τμήματος αντικαθίσταται από το snapshot. Μένουν μόνο εγγραφές νεότερες από αυτό: αλλαγές
     * που έγιναν στο govapp αφού διαβάστηκε το snapshot και έφτασαν εδώ πριν από αυτό.
     */
    private void replaceDepartment(WorkerEvent e) {
        Timestamp at = ts(e.occurredAt());
        jdbc.update(
                "DELETE FROM stats.application_state WHERE department_id IS NOT DISTINCT FROM CAST(? AS BIGINT)"
                        + " AND updated_at <= CAST(? AS TIMESTAMPTZ)",
                e.departmentId(), at);
        jdbc.update(
                "DELETE FROM stats.report_state WHERE department_id IS NOT DISTINCT FROM CAST(? AS BIGINT)"
                        + " AND updated_at <= CAST(? AS TIMESTAMPTZ)",
                e.departmentId(), at);
        List<Object[]> apps = new ArrayList<>();
        for (WorkerEvent.ApplicationState a : e.applications()) {
            apps.add(new Object[] {
                a.id(), e.departmentId(), a.status(), a.overdue(), ts(a.submittedAt()), ts(a.decidedAt()), at
            });
        }
        List<Object[]> reports = new ArrayList<>();
        for (WorkerEvent.ReportState r : e.reports()) {
            reports.add(new Object[] {r.id(), e.departmentId(), r.status(), at});
        }
        if (!apps.isEmpty()) {
            jdbc.batchUpdate(UPSERT_APPLICATION, apps);
        }
        if (!reports.isEmpty()) {
            jdbc.batchUpdate(UPSERT_REPORT, reports);
        }
    }

    private void rememberDepartment(Long departmentId, String name) {
        if (departmentId == null) {
            return;
        }
        jdbc.update(
                """
                INSERT INTO stats.department AS d (department_id, name) VALUES (?, ?)
                ON CONFLICT (department_id) DO UPDATE SET name = COALESCE(EXCLUDED.name, d.name)
                """,
                departmentId, name);
    }

    /** Τα στατιστικά, με τους ίδιους κανόνες που μετρά και το govapp από τη βάση του. */
    @Transactional(readOnly = true)
    public StatsSnapshot snapshot(String worker, WorkerEvent last, Instant now) {
        Map<String, Long> apps = countsByStatus("stats.application_state", WorkerEvent.APPLICATION_STATUSES);
        Map<String, Long> reports = countsByStatus("stats.report_state", WorkerEvent.REPORT_STATUSES);

        List<StatsSnapshot.DepartmentRow> byDepartment = jdbc.query(
                """
                SELECT a.department_id, d.name,
                       count(*) FILTER (WHERE a.status = 'PENDING')                 AS pending,
                       count(*) FILTER (WHERE a.status = 'APPROVED')                AS approved,
                       count(*) FILTER (WHERE a.status = 'REJECTED')                AS rejected,
                       count(*) FILTER (WHERE a.status = 'PENDING' AND a.overdue)  AS overdue
                FROM stats.application_state a
                LEFT JOIN stats.department d ON d.department_id = a.department_id
                WHERE a.department_id IS NOT NULL
                GROUP BY a.department_id, d.name
                ORDER BY a.department_id
                """,
                (rs, i) -> new StatsSnapshot.DepartmentRow(
                        rs.getLong("department_id"),
                        rs.getString("name"),
                        rs.getLong("pending"),
                        rs.getLong("approved"),
                        rs.getLong("rejected"),
                        rs.getLong("overdue")));
        long overdueTotal = byDepartment.stream().mapToLong(StatsSnapshot.DepartmentRow::overdue).sum();

        // Όπως το govapp: σε ακέραια δευτερόλεπτα, μόνο για όσα έχουν απόφαση.
        Double averageHours = jdbc.queryForObject(
                """
                SELECT avg(floor(extract(EPOCH FROM (decided_at - submitted_at)))) / 3600.0
                FROM stats.application_state
                WHERE decided_at IS NOT NULL AND submitted_at IS NOT NULL
                """,
                Double.class);
        Long processed = jdbc.queryForObject("SELECT count(*) FROM stats.processed_event", Long.class);
        Long duplicates = jdbc.queryForObject("SELECT value FROM stats.counter WHERE name = 'duplicates'", Long.class);

        return new StatsSnapshot(
                worker,
                now,
                last == null ? null : last.eventId(),
                last == null ? null : last.type(),
                last == null ? null : last.correlationId(),
                processed == null ? 0 : processed,
                duplicates == null ? 0 : duplicates,
                apps,
                overdueTotal,
                averageHours,
                reports,
                byDepartment);
    }

    private Map<String, Long> countsByStatus(String table, Set<String> statuses) {
        Map<String, Long> counts = new LinkedHashMap<>();
        statuses.stream().sorted().forEach(s -> counts.put(s, 0L));
        jdbc.query(
                "SELECT status, count(*) AS n FROM " + table + " GROUP BY status",
                rs -> {
                    counts.put(rs.getString("status"), rs.getLong("n"));
                });
        return counts;
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
