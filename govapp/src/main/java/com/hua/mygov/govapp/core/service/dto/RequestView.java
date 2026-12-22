package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * RequestView (DTO): ένα αίτημα όπως το βλέπει ο πολίτης που το υπέβαλε ή ο αρμόδιος υπάλληλος.
 * <p>
 * Δεν περιέχει idempotency key, hash περιεχομένου ή διαδρομές αρχείων στον δίσκο.
 *
 * @see com.hua.mygov.govapp.core.model.entity.Application
 */
@Schema(description = "Αίτημα όπως το βλέπει ο πολίτης που το υπέβαλε ή ο αρμόδιος υπάλληλος")
public record RequestView(
        @Schema(description = "Αναγνωριστικό αιτήματος", example = "41")
        long id,
        @Schema(description = "Αριθμός πρωτοκόλλου", example = "MCG-2026-000041")
        String protocolNumber,
        @Schema(description = "Αναγνωριστικό τύπου αιτήματος", example = "2")
        Long applicationTypeId,
        @Schema(description = "Όνομα τύπου αιτήματος", example = "Βεβαίωση μόνιμης κατοικίας")
        String applicationTypeName,
        @Schema(description = "Αρμόδιο τμήμα", example = "Δημοτολόγιο")
        String departmentName,
        @Schema(description = "Κατάσταση αιτήματος", example = "PENDING")
        Applicationstatus status,
        @Schema(description = "Περιγραφή του πολίτη")
        String description,
        @Schema(description = "Χρόνος υποβολής (UTC)", example = "2026-12-22T09:14:03Z")
        Instant submittedAt,
        @Schema(description = "Χρόνος απόφασης· null όσο το αίτημα είναι PENDING")
        Instant decidedAt,
        @Schema(description = "Αιτιολογία απόφασης· υποχρεωτική στην απόρριψη")
        String decisionReason,
        @Schema(description = "Το αίτημα ξεπέρασε την προθεσμία του τύπου του", example = "false")
        boolean overdue
) {}
