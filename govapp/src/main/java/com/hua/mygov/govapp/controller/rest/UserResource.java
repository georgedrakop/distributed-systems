package com.hua.mygov.govapp.controller.rest;

import com.hua.mygov.govapp.controller.rest.error.ApiError;
import com.hua.mygov.govapp.core.service.UserDataService;
import com.hua.mygov.govapp.core.service.dto.PageView;
import com.hua.mygov.govapp.core.service.dto.UserView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for managing {@code User} resource (integration, μόνο ανάγνωση).
 */
@RestController
@RequestMapping(value = "/api/v1/user", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Integration", description = "Δεδομένα για εξωτερικά συστήματα (ρόλος INTEGRATION_READ)")
public class UserResource {

    private final UserDataService userDataService;

    public UserResource(final UserDataService userDataService) {
        if (userDataService == null) throw new NullPointerException();
        this.userDataService = userDataService;
    }

    @Operation(
            summary = "Ενεργοί χρήστες ανά σελίδα",
            description = "Χρήστες με status ACTIVE (επιβεβαιωμένο email), ταξινομημένοι κατά id. "
                    + "Δεν επιστρέφονται κωδικοί ή email.")
    @ApiResponse(responseCode = "200", description = "Μία σελίδα ενεργών χρηστών")
    @ApiResponse(responseCode = "400", description = "Μη έγκυρο page ή size",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Χωρίς token ή με μη έγκυρο token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Το token δεν έχει τον ρόλο INTEGRATION_READ",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PreAuthorize("hasRole('INTEGRATION_READ')")
    @GetMapping("/active")
    public PageView<UserView> activeUsers(
            @Parameter(description = "Αριθμός σελίδας (από 0)", schema = @Schema(minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") final int page,
            @Parameter(description = "Εγγραφές ανά σελίδα",
                    schema = @Schema(minimum = "1", maximum = "" + PageView.MAX_SIZE, defaultValue = "" + PageView.DEFAULT_SIZE))
            @RequestParam(defaultValue = "" + PageView.DEFAULT_SIZE) final int size) {
        return this.userDataService.getActiveUsers(page, size);
    }
}
