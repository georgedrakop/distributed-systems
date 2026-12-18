package com.hua.mygov.govapp.controller.rest;

import com.hua.mygov.govapp.controller.rest.error.ApiError;
import com.hua.mygov.govapp.controller.rest.model.LoginRequest;
import com.hua.mygov.govapp.controller.rest.model.LoginResponse;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.security.JwtService;
import com.hua.mygov.govapp.core.service.features.auth.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for authentication (χρήστες: Πολίτης, Υπάλληλος, Admin).
 * <p>
 * Ο έλεγχος στοιχείων γίνεται στο {@link AuthService#authenticate}: ίδιο 401 για άγνωστο χρήστη, λάθος κωδικό ή
 * λογαριασμό που δεν έχει επιβεβαιωθεί, ώστε η απάντηση να μην αποκαλύπτει ποιοι λογαριασμοί υπάρχουν.
 */
@RestController
@RequestMapping(value = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Auth", description = "Έκδοση JWT για χρήστες και για εξωτερικά συστήματα")
public class UserAuthResource {

    private final AuthService authService;
    private final JwtService jwtService;

    public UserAuthResource(final AuthService authService, final JwtService jwtService) {
        if (authService == null) throw new NullPointerException();
        if (jwtService == null) throw new NullPointerException();
        this.authService = authService;
        this.jwtService = jwtService;
    }

    @Operation(
            summary = "Σύνδεση χρήστη (JWT)",
            description = "Username ή email και κωδικός. Επιστρέφει JWT με τον ρόλο του χρήστη. "
                    + "Το token μπαίνει στο header Authorization: Bearer <token>.")
    @ApiResponse(responseCode = "200", description = "Επιτυχία")
    @ApiResponse(responseCode = "400", description = "Λείπουν πεδία ή μη έγκυρο JSON",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Λάθος στοιχεία ή λογαριασμός χωρίς επιβεβαίωση email",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @SecurityRequirements // δημόσιο endpoint
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid final LoginRequest loginRequest) {
        final User user = this.authService.authenticate(loginRequest.usernameOrEmail(), loginRequest.password());
        // subject = username: το CurrentUserProvider βρίσκει από αυτό τον χρήστη (και το id του για την ιδιοκτησία)
        final String token = this.jwtService.issue(user.getUsername(), List.of(user.getRole().name()));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new LoginResponse(token, "Bearer", this.jwtService.expiresIn(), user.getId(), user.getRole()));
    }
}
