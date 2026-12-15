package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * RequestDetailsView (DTO): το αίτημα μαζί με τα ισχύοντα δικαιολογητικά και το ιστορικό καταστάσεων.
 */
public record RequestDetailsView(
        RequestView request,
        List<DocumentView> currentDocuments,
        List<HistoryEntryView> history
) {

    /** Δικαιολογητικό χωρίς τη διαδρομή του αρχείου στον server. */
    public record DocumentView(
            long id,
            String documentType,
            String fileName,
            String contentType,
            long sizeBytes,
            LocalDateTime uploadedAt
    ) {}

    /** Μία αλλαγή κατάστασης. Του χρήστη που την έκανε φαίνεται μόνο ο ρόλος. */
    public record HistoryEntryView(
            Applicationstatus fromStatus,
            Applicationstatus toStatus,
            String changedByRole,
            String reason,
            Instant changedAt
    ) {}
}
