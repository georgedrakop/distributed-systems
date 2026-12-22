package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * General view of {@link com.hua.mygov.govapp.core.model.entity.Application} entity.
 * <p>
 * Δεν περιέχει την ελεύθερη περιγραφή του πολίτη, το idempotency key ή το hash του payload.
 *
 * @see com.hua.mygov.govapp.core.model.entity.Application
 */
@Schema(description = "Ενεργό αίτημα για εξωτερικό σύστημα (INTEGRATION_READ)")
public record ApplicationView(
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
        @Schema(description = "Χρόνος υποβολής (UTC)", example = "2026-12-22T09:14:03Z")
        Instant submittedAt,
        @Schema(description = "Το αίτημα ξεπέρασε την προθεσμία του τύπου του", example = "false")
        boolean overdue,
        @Schema(description = "Ο πολίτης που υπέβαλε το αίτημα")
        UserView citizen,
        @Schema(description = "Ο υπάλληλος στον οποίο έχει ανατεθεί· null αν δεν έχει ανατεθεί")
        UserView assignedEmployee
) {}
