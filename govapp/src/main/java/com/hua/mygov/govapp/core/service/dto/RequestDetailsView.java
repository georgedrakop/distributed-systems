package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * RequestDetailsView (DTO): το αίτημα μαζί με τα ισχύοντα δικαιολογητικά και το ιστορικό καταστάσεων.
 */
@Schema(description = "Αίτημα με τα ισχύοντα δικαιολογητικά και το ιστορικό του")
public record RequestDetailsView(
        @Schema(description = "Τα στοιχεία του αιτήματος")
        RequestView request,
        @Schema(description = "Το νεότερο δικαιολογητικό ανά τύπο")
        List<DocumentView> currentDocuments,
        @Schema(description = "Οι αλλαγές κατάστασης, με χρονική σειρά")
        List<HistoryEntryView> history
) {

    /** Δικαιολογητικό χωρίς τη διαδρομή του αρχείου στον server. */
    @Schema(description = "Δικαιολογητικό χωρίς τη διαδρομή του αρχείου στον server")
    public record DocumentView(
            @Schema(description = "Αναγνωριστικό δικαιολογητικού", example = "15")
            long id,
            @Schema(description = "Τύπος δικαιολογητικού", example = "Ταυτότητα")
            String documentType,
            @Schema(description = "Όνομα αρχείου", example = "tautotita.pdf")
            String fileName,
            @Schema(description = "Τύπος περιεχομένου", example = "application/pdf")
            String contentType,
            @Schema(description = "Μέγεθος σε bytes (έως 5 MB)", example = "204800")
            long sizeBytes,
            @Schema(description = "Χρόνος ανεβάσματος", example = "2026-12-22T11:14:03")
            LocalDateTime uploadedAt
    ) {}

    /** Μία αλλαγή κατάστασης. Του χρήστη που την έκανε φαίνεται μόνο ο ρόλος. */
    @Schema(description = "Μία αλλαγή κατάστασης· του χρήστη φαίνεται μόνο ο ρόλος")
    public record HistoryEntryView(
            @Schema(description = "Προηγούμενη κατάσταση· null στην υποβολή")
            Applicationstatus fromStatus,
            @Schema(description = "Νέα κατάσταση", example = "APPROVED")
            Applicationstatus toStatus,
            @Schema(description = "Ρόλος του χρήστη που έκανε την αλλαγή", example = "EMPLOYEE")
            String changedByRole,
            @Schema(description = "Αιτιολογία ή σχόλιο της αλλαγής")
            String reason,
            @Schema(description = "Χρόνος αλλαγής (UTC)", example = "2026-12-22T12:00:00Z")
            Instant changedAt
    ) {}
}
