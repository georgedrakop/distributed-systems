package com.hua.mygov.govapp.controller.rest;

import com.hua.mygov.govapp.controller.rest.error.ApiError;
import com.hua.mygov.govapp.controller.rest.model.ClientTokenRequest;
import com.hua.mygov.govapp.controller.rest.model.ClientTokenResponse;
import com.hua.mygov.govapp.core.security.ClientDetails;
import com.hua.mygov.govapp.core.security.ClientDetailsService;
import com.hua.mygov.govapp.core.security.JwtService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * REST controller for authentication (integration clients).
 */
@RestController
@RequestMapping(value = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Auth", description = "Έκδοση JWT για εξωτερικά συστήματα (integration clients)")
public class ClientAuthResource {

    private final ClientDetailsService clientDetailsService;
    private final JwtService jwtService;

    public ClientAuthResource(final ClientDetailsService clientDetailsService, final JwtService jwtService) {
        if (clientDetailsService == null) throw new NullPointerException();
        if (jwtService == null) throw new NullPointerException();
        this.clientDetailsService = clientDetailsService;
        this.jwtService = jwtService;
    }

    @Operation(
            summary = "Token για integration client",
            description = "Δέχεται clientId και clientSecret και επιστρέφει JWT με τους ρόλους του client "
                    + "(π.χ. INTEGRATION_READ). Το token μπαίνει στο header Authorization: Bearer <token>.")
    @ApiResponse(responseCode = "200", description = "Επιτυχία")
    @ApiResponse(responseCode = "400", description = "Λείπουν πεδία ή μη έγκυρο JSON",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Λάθος clientId ή clientSecret",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @SecurityRequirements // δημόσιο endpoint: δεν χρειάζεται token
    @PostMapping(value = "/client-tokens", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ClientTokenResponse> clientToken(@RequestBody @Valid final ClientTokenRequest clientTokenRequest) {
        final String clientId = clientTokenRequest.clientId();
        final String clientSecret = clientTokenRequest.clientSecret();

        // Step 1: Find and authenticate Client.
        final ClientDetails client = this.clientDetailsService.authenticate(clientId, clientSecret).orElse(null);
        if (client == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Λάθος στοιχεία client");
        }

        // Step 2: Issue token.
        final String token = this.jwtService.issue("client:" + client.id(), client.roles());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore()) // το token να μην αποθηκεύεται σε cache
                .body(new ClientTokenResponse(token, "Bearer", this.jwtService.expiresIn()));
    }
}
