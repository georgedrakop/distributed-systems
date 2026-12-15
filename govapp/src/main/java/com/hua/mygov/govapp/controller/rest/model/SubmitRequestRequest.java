package com.hua.mygov.govapp.controller.rest.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Σώμα του POST /api/v1/requests. Τα δικαιολογητικά ανεβαίνουν από το Web UI (multipart)· μέσω REST υποβάλλονται
 * τύποι αιτημάτων χωρίς υποχρεωτικά δικαιολογητικά, αλλιώς 400 με τη λίστα όσων λείπουν.
 *
 * @see com.hua.mygov.govapp.controller.rest.RequestResource
 */
public record SubmitRequestRequest(
        @Schema(description = "Id τύπου αιτήματος από τον κατάλογο", example = "1")
        @NotNull Long applicationTypeId,
        @Schema(description = "Περιγραφή του πολίτη (προαιρετική)", example = "Χρειάζομαι πιστοποιητικό για τράπεζα")
        @Size(max = 2000) String description
) {}
