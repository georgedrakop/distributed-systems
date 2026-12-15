package com.hua.mygov.govapp.controller.rest.model;

import com.hua.mygov.govapp.core.service.model.ServiceCommands.Decision;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Σώμα του POST /api/v1/staff/requests/{id}/decision.
 *
 * @see com.hua.mygov.govapp.controller.rest.StaffRequestResource
 */
public record DecisionRequest(
        @Schema(description = "APPROVE ή REJECT", example = "REJECT")
        @NotNull Decision decision,
        @Schema(description = "Αιτιολογία· υποχρεωτική στην απόρριψη (BR-05)", example = "Ελλιπή στοιχεία")
        @Size(max = 2000) String reason
) {}
