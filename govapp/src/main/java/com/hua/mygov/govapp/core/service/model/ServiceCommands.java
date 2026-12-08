package com.hua.mygov.govapp.core.service.model;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Role;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Είσοδοι (commands) των services. Οι controllers μετατρέπουν τα DTO τους σε αυτά μέσω mapper.
 * Η Bean Validation γίνεται στα DTO· τα services ξαναελέγχουν τους επιχειρησιακούς κανόνες.
 */
public final class ServiceCommands {

    private ServiceCommands() {
    }

    /** UC-01 */
    public record RegisterCommand(String username, String email, String password) {
    }

    /** UC-04. idempotencyKey: προαιρετικό (επέκταση A2, header Idempotency-Key). */
    public record SubmitApplicationCommand(Long applicationTypeId, String description,
                                           List<FileUpload> files, String idempotencyKey) {
    }

    /** UC-08: όλα τα πεδία προαιρετικά. */
    public record ApplicationFilter(Long applicationTypeId, Applicationstatus status,
                                    Instant from, Instant to, Boolean overdue, boolean onlyAssignedToMe) {
        public static ApplicationFilter none() {
            return new ApplicationFilter(null, null, null, null, null, false);
        }
    }

    /** UC-11 */
    public enum Decision {
        APPROVE, REJECT
    }

    /** UC-05 */
    public record ProblemReportCommand(Long departmentId, String title, String description,
                                       String location, FileUpload photo) {
    }

    /** UC-07 */
    public record BookAppointmentCommand(Long departmentId, LocalDate date, LocalTime startTime,
                                         Long applicationId) {
    }

    /** UC-13 / UC-14 */
    public record ApplicationTypeCommand(String name, String description, Long departmentId,
                                         String mitosId, Integer deadlineDays) {
    }

    /** UC-13: δικαιολογητικό τύπου */
    public record RequirementCommand(String name, boolean mandatory, String instructions) {
    }

    /** UC-15: ένα διάστημα ωραρίου */
    public record ScheduleEntryCommand(DayOfWeek dayOfWeek, LocalTime openTime, LocalTime closeTime,
                                       int slotMinutes) {
    }

    /** ΠΑ-02: λογαριασμοί υπαλλήλων/admin δημιουργούνται από Admin */
    public record StaffAccountCommand(String username, String email, String password, Role role,
                                      Long departmentId) {
    }
}
