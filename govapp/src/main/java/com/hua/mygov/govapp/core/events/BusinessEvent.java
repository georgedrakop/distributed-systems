package com.hua.mygov.govapp.core.events;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.hua.mygov.govapp.core.correlation.CorrelationId;
import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ProblemReport;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Επιχειρηματικό γεγονός του govapp, όπως γράφεται στο topic {@code govapp.changes} (JSON, σχήμα v1).
 * Μεταφέρει την κατάσταση της οντότητας μετά την αλλαγή, ώστε ο consumer να μη χρειάζεται τη βάση του govapp.
 *
 * <table>
 *   <tr><th>type</th><th>πότε</th><th>πεδία</th></tr>
 *   <tr><td>{@code APPLICATION_STATUS_CHANGED}</td><td>υποβολή, ανάθεση, συμπλήρωση, απόφαση</td>
 *       <td>entityId, fromStatus, toStatus, overdue, submittedAt, decidedAt</td></tr>
 *   <tr><td>{@code APPLICATION_OVERDUE}</td><td>το αίτημα ξεπέρασε την προθεσμία (UC-17)</td><td>entityId</td></tr>
 *   <tr><td>{@code REPORT_STATUS_CHANGED}</td><td>υποβολή, ανάληψη, επίλυση, απόρριψη αναφοράς</td>
 *       <td>entityId, toStatus</td></tr>
 *   <tr><td>{@code DEPARTMENT_SNAPSHOT}</td><td>συγχρονισμός από τον admin</td><td>applications, reports</td></tr>
 * </table>
 *
 * @param schemaVersion έκδοση του σχήματος· ο consumer απορρίπτει ό,τι δεν γνωρίζει
 * @param eventId       μοναδικό ανά γεγονός· με αυτό ο consumer αναγνωρίζει τις διπλές παραδόσεις
 * @param occurredAt    πότε έγινε η αλλαγή· ο consumer δεν γράφει παλαιότερη κατάσταση πάνω σε νεότερη
 * @param correlationId το correlation ID του αιτήματος HTTP που προκάλεσε την αλλαγή
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BusinessEvent(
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

    /** Η κατάσταση ενός αιτήματος μέσα σε {@code DEPARTMENT_SNAPSHOT}. */
    public record ApplicationState(Long id, String status, boolean overdue, Instant submittedAt, Instant decidedAt) {
    }

    /** Η κατάσταση μιας αναφοράς μέσα σε {@code DEPARTMENT_SNAPSHOT}. */
    public record ReportState(Long id, String status) {
    }

    /** Το κλειδί στον Kafka: το τμήμα, ώστε τα γεγονότα του ίδιου τμήματος να μένουν με τη σειρά τους. */
    public String key() {
        return departmentId == null ? "all" : departmentId.toString();
    }

    public static BusinessEvent applicationChanged(Application app, Applicationstatus from, Applicationstatus to,
                                                   Instant at) {
        Department d = departmentOf(app);
        return new BusinessEvent(SCHEMA_VERSION, newId(), APPLICATION_STATUS_CHANGED, at, CorrelationId.currentOrNew(),
                d == null ? null : d.getId(), d == null ? null : d.getName(),
                app.getId(), from == null ? null : from.name(), to.name(), app.isOverdue(),
                app.getSubmittedAt(), app.getDecidedAt(), null, null);
    }

    public static BusinessEvent applicationOverdue(Application app, Instant at) {
        Department d = departmentOf(app);
        return new BusinessEvent(SCHEMA_VERSION, newId(), APPLICATION_OVERDUE, at, CorrelationId.currentOrNew(),
                d == null ? null : d.getId(), d == null ? null : d.getName(),
                app.getId(), null, null, true, null, null, null, null);
    }

    public static BusinessEvent reportChanged(ProblemReport report, Instant at) {
        Department d = report.getDepartment();
        return new BusinessEvent(SCHEMA_VERSION, newId(), REPORT_STATUS_CHANGED, at, CorrelationId.currentOrNew(),
                d == null ? null : d.getId(), d == null ? null : d.getName(),
                report.getId(), null, report.getProblemstatus().name(), null, null, null, null, null);
    }

    /** Όλα τα αιτήματα και οι αναφορές ενός τμήματος ({@code department == null}: όσα δεν ανήκουν σε τμήμα). */
    public static BusinessEvent departmentSnapshot(Department department, List<Application> apps,
                                                   List<ProblemReport> reportList, Instant at) {
        List<ApplicationState> appStates = apps.stream()
                .map(a -> new ApplicationState(a.getId(), a.getStatus().name(), a.isOverdue(),
                        a.getSubmittedAt(), a.getDecidedAt()))
                .toList();
        List<ReportState> reportStates = reportList.stream()
                .map(r -> new ReportState(r.getId(), r.getProblemstatus().name()))
                .toList();
        return new BusinessEvent(SCHEMA_VERSION, newId(), DEPARTMENT_SNAPSHOT, at, CorrelationId.currentOrNew(),
                department == null ? null : department.getId(), department == null ? null : department.getName(),
                null, null, null, null, null, null, appStates, reportStates);
    }

    static Department departmentOf(Application app) {
        return app.getApplicationtype() == null ? null : app.getApplicationtype().getDepartment();
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
