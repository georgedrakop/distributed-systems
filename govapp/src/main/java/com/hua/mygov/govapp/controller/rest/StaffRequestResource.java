package com.hua.mygov.govapp.controller.rest;

import com.hua.mygov.govapp.controller.rest.error.ApiError;
import com.hua.mygov.govapp.controller.rest.model.DecisionRequest;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.dto.RequestDetailsView;
import com.hua.mygov.govapp.core.service.dto.RequestView;
import com.hua.mygov.govapp.core.service.features.request.StaffRequestService;
import com.hua.mygov.govapp.core.service.mapper.RequestMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller για τον υπάλληλο: προβολή και απόφαση στα αιτήματα του τμήματός του (UC-08, UC-11).
 * <p>
 * Αρμοδιότητα: το service ελέγχει ότι ο υπάλληλος ανήκει στο τμήμα του τύπου αιτήματος, αλλιώς 403.
 */
@RestController
@RequestMapping(value = "/api/v1/staff/requests", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Αιτήματα υπαλλήλου", description = "Προβολή και απόφαση για αιτήματα του τμήματος (ρόλος EMPLOYEE)")
public class StaffRequestResource {

    private final StaffRequestService staffRequestService;
    private final RequestMapper requestMapper;
    private final CurrentUserProvider currentUserProvider;

    public StaffRequestResource(final StaffRequestService staffRequestService,
                                final RequestMapper requestMapper,
                                final CurrentUserProvider currentUserProvider) {
        if (staffRequestService == null) throw new NullPointerException();
        if (requestMapper == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        this.staffRequestService = staffRequestService;
        this.requestMapper = requestMapper;
        this.currentUserProvider = currentUserProvider;
    }

    @Operation(summary = "Αίτημα του τμήματός μου", description = "Αίτημα με δικαιολογητικά και ιστορικό.")
    @ApiResponse(responseCode = "200", description = "Επιτυχία")
    @ApiResponse(responseCode = "401", description = "Χωρίς token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Όχι υπάλληλος ή αίτημα άλλου τμήματος",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Το αίτημα δεν υπάρχει",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PreAuthorize("hasRole('EMPLOYEE')")
    @GetMapping("/{id}")
    public RequestDetailsView request(@PathVariable("id") final long id) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        return this.requestMapper.convertStaffViewToRequestDetailsView(
                this.staffRequestService.getForStaff(employeeId, id));
    }

    @Operation(
            summary = "Απόφαση: έγκριση ή απόρριψη",
            description = "Αλλάζει την κατάσταση από PENDING σε APPROVED ή REJECTED και γράφει ιστορικό στην ίδια "
                    + "συναλλαγή (TX-2), με κλείδωμα της γραμμής (FOR UPDATE). Η απόρριψη απαιτεί αιτιολογία.")
    @ApiResponse(responseCode = "200", description = "Η απόφαση καταχωρίστηκε")
    @ApiResponse(responseCode = "400", description = "Απόρριψη χωρίς αιτιολογία, άκυρη απόφαση ή άκυρο JSON",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Χωρίς token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Όχι υπάλληλος ή αίτημα άλλου τμήματος",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Το αίτημα δεν υπάρχει",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Έχει ήδη αποφασιστεί ή το επεξεργάζεται άλλος αυτή τη στιγμή",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PreAuthorize("hasRole('EMPLOYEE')")
    @PostMapping(value = "/{id}/decision", consumes = MediaType.APPLICATION_JSON_VALUE)
    public RequestView decide(@PathVariable("id") final long id, @RequestBody @Valid final DecisionRequest body) {
        final long employeeId = this.currentUserProvider.requiredEmployeeId();
        return this.requestMapper.convertApplicationToRequestView(
                this.staffRequestService.decide(employeeId, id, body.decision(), body.reason()));
    }
}
