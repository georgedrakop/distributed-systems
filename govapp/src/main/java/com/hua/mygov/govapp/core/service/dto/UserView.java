package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * UserView (DTO) that includes only information to be exposed.
 * <p>
 * Δεν περιέχει κωδικό, hash κωδικού επιβεβαίωσης ή email: το εξωτερικό σύστημα παίρνει μόνο ό,τι χρειάζεται.
 *
 * @see com.hua.mygov.govapp.core.model.entity.User
 */
@Schema(description = "Χρήστης χωρίς ευαίσθητα πεδία (χωρίς email, κωδικό και στοιχεία επαλήθευσης)")
public record UserView(
        @Schema(description = "Αναγνωριστικό χρήστη", example = "7")
        long id,
        @Schema(description = "Όνομα χρήστη", example = "maria.p")
        String username,
        @Schema(description = "Ρόλος", example = "CITIZEN")
        Role role,
        @Schema(description = "Κατάσταση λογαριασμού", example = "ACTIVE")
        UserStatus status,
        @Schema(description = "Τμήμα του υπαλλήλου· null για πολίτες", example = "1")
        Long departmentId,
        @Schema(description = "Όνομα τμήματος· null για πολίτες", example = "Δημοτολόγιο")
        String departmentName,
        @Schema(description = "Χρόνος δημιουργίας λογαριασμού (UTC)", example = "2026-12-01T10:00:00Z")
        Instant createdAt
) {}
