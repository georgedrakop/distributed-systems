package com.hua.mygov.govapp.controller.rest;

import com.hua.mygov.govapp.controller.rest.error.ApiError;
import com.hua.mygov.govapp.controller.rest.model.SubmitRequestRequest;
import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.dto.RequestDetailsView;
import com.hua.mygov.govapp.core.service.dto.RequestView;
import com.hua.mygov.govapp.core.service.features.request.RequestService;
import com.hua.mygov.govapp.core.service.features.request.RequestSubmissionService;
import com.hua.mygov.govapp.core.service.mapper.RequestMapper;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.SubmitApplicationCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * REST controller for managing the citizen's own {@code Application} resource (UC-05, UC-06).
 * <p>
 * Ιδιοκτησία: το id του πολίτη έρχεται ΠΑΝΤΑ από το token (CurrentUserProvider), ποτέ από το request. Το service
 * ψάχνει με {@code findByIdAndUserId}, άρα ξένο αίτημα δίνει 404, χωρίς να φαίνεται αν υπάρχει (BR-03).
 */
@RestController
@RequestMapping(value = "/api/v1/requests", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Αιτήματα πολίτη", description = "Υποβολή και παρακολούθηση των αιτημάτων του συνδεδεμένου πολίτη")
public class RequestResource {

    private final RequestService requestService;
    private final RequestSubmissionService requestSubmissionService;
    private final RequestMapper requestMapper;
    private final CurrentUserProvider currentUserProvider;

    public RequestResource(final RequestService requestService,
                           final RequestSubmissionService requestSubmissionService,
                           final RequestMapper requestMapper,
                           final CurrentUserProvider currentUserProvider) {
        if (requestService == null) throw new NullPointerException();
        if (requestSubmissionService == null) throw new NullPointerException();
        if (requestMapper == null) throw new NullPointerException();
        if (currentUserProvider == null) throw new NullPointerException();
        this.requestService = requestService;
        this.requestSubmissionService = requestSubmissionService;
        this.requestMapper = requestMapper;
        this.currentUserProvider = currentUserProvider;
    }

    @Operation(summary = "Τα αιτήματά μου", description = "Όλα τα αιτήματα του συνδεδεμένου πολίτη, νεότερα πρώτα.")
    @ApiResponse(responseCode = "200", description = "Επιτυχία")
    @ApiResponse(responseCode = "401", description = "Χωρίς token ή με μη έγκυρο token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Ο χρήστης δεν είναι πολίτης",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PreAuthorize("hasRole('CITIZEN')")
    @GetMapping("")
    public List<RequestView> myRequests() {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        return this.requestService.getMyApplications(citizenId).stream()
                .map(this.requestMapper::convertApplicationToRequestView)
                .toList();
    }

    @Operation(summary = "Ένα αίτημά μου", description = "Αίτημα με ισχύοντα δικαιολογητικά και ιστορικό. "
            + "Αίτημα άλλου πολίτη ή ανύπαρκτο δίνει 404 (ίδια απάντηση, ώστε να μη φαίνεται αν υπάρχει).")
    @ApiResponse(responseCode = "200", description = "Επιτυχία")
    @ApiResponse(responseCode = "401", description = "Χωρίς token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Ο χρήστης δεν είναι πολίτης",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Δεν υπάρχει ή ανήκει σε άλλον πολίτη",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PreAuthorize("hasRole('CITIZEN')")
    @GetMapping("/{id}")
    public RequestDetailsView myRequest(@PathVariable("id") final long id) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        return this.requestMapper.convertCitizenViewToRequestDetailsView(
                this.requestService.getMyApplication(citizenId, id));
    }

    @Operation(
            summary = "Υποβολή αιτήματος",
            description = "Δημιουργεί αίτημα σε κατάσταση PENDING με μοναδικό αριθμό πρωτοκόλλου (TX-1). "
                    + "Με header Idempotency-Key: ίδιο κλειδί και ίδιο σώμα επιστρέφει το ΙΔΙΟ αίτημα χωρίς δεύτερη "
                    + "καταχώριση· ίδιο κλειδί με άλλο σώμα δίνει 409 (επέκταση A2).")
    @ApiResponse(responseCode = "201", description = "Δημιουργήθηκε· header Location με το URL του αιτήματος")
    @ApiResponse(responseCode = "400", description = "Λείπει ο τύπος, άκυρο JSON ή λείπουν υποχρεωτικά δικαιολογητικά",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Χωρίς token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Ο χρήστης δεν είναι πολίτης",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Ο τύπος αιτήματος δεν υπάρχει ή δεν είναι ενεργός",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Ίδιο Idempotency-Key με διαφορετικό σώμα",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PreAuthorize("hasRole('CITIZEN')")
    @PostMapping(value = "", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RequestView> submit(
            @Parameter(description = "Μοναδικό κλειδί ανά προσπάθεια υποβολής (π.χ. UUID), έως 100 χαρακτήρες")
            @RequestHeader(value = "Idempotency-Key", required = false) final String idempotencyKey,
            @RequestBody @Valid final SubmitRequestRequest body) {
        final long citizenId = this.currentUserProvider.requiredCitizenId();
        final Application application = this.requestSubmissionService.submit(citizenId, new SubmitApplicationCommand(
                body.applicationTypeId(), body.description(), List.of(), idempotencyKey));
        final URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/requests/{id}")
                .buildAndExpand(application.getId())
                .toUri();
        return ResponseEntity.created(location).body(this.requestMapper.convertApplicationToRequestView(application));
    }
}
