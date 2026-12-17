package com.hua.mygov.govapp.core.service.model;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Problemstatus;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Αποτελέσματα των services. Περιέχουν entities· οι controllers τα μετατρέπουν σε DTO με τους mappers.
 */
public final class ServiceResults {

    private ServiceResults() {
    }

    /** Πώς πήγε η αποστολή του κωδικού επαλήθευσης (UC-01, D5/D6a). */
    public enum EmailDelivery {
        /** Το Gmail επιβεβαίωσε την αποστολή. */
        SENT,
        /** Timeout: το email ΜΠΟΡΕΙ να έχει σταλεί. Ο χρήστης μπορεί να ζητήσει επαναποστολή. */
        UNCERTAIN,
        /** Το Gmail δεν ήταν διαθέσιμο ή απέρριψε την κλήση. Ο λογαριασμός υπάρχει ως PENDING. */
        NOT_SENT
    }

    public record RegistrationResult(Long userId, String email, EmailDelivery delivery, String message) {
    }

    /** UC-03: τύπος αιτήματος με δικαιολογητικά και, αν απάντησε, τα στοιχεία του MITOS. */
    public record ServiceDetails(ApplicationType type, List<DocumentRequirement> requirements,
                                 ProcedureDTO procedure, boolean mitosAvailable, String mitosMessage) {
    }

    /** UC-06: ό,τι βλέπει ο πολίτης. Μόνο δημόσια σχόλια. */
    public record CitizenApplicationView(Application application, List<Document> documents,
                                         List<Document> currentDocuments, List<Comment> publicComments,
                                         List<StatusHistory> history) {
    }

    /** UC-08 έως UC-11: ό,τι βλέπει ο υπάλληλος. Όλα τα σχόλια. */
    public record StaffApplicationView(Application application, List<Document> documents,
                                       List<Document> currentDocuments, List<Comment> comments,
                                       List<StatusHistory> history) {
    }
    /** Αποτέλεσμα εισαγωγής δικαιολογητικών από το MITOS (UC-13). */
    public record MitosImportResult(int added, int skipped, String procedureTitle) {
    }

    /** Αρχείο για λήψη (έλεγχος πρόσβασης έχει ήδη γίνει). */
    public record DocumentFile(Document document, Path path) {
    }

    /** UC-07 */
    public record Slot(LocalDate date, LocalTime startTime, LocalTime endTime) {
    }

    /** UC-16 */
    public record DepartmentStats(Long departmentId, String departmentName, long pending, long approved,
                                  long rejected, long overdue) {
    }

    public record Statistics(Map<Applicationstatus, Long> applicationsByStatus,
                             List<DepartmentStats> byDepartment,
                             Double averageDecisionHours,
                             long overdueTotal,
                             Map<Problemstatus, Long> reportsByStatus) {
    }
}
