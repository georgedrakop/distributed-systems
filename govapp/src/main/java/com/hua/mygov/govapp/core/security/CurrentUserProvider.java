package com.hua.mygov.govapp.core.security;

import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Component for providing the current user.
 *
 * @see CurrentUser
 */
@Component
public final class CurrentUserProvider {

    private final UserRepository userRepository;

    public CurrentUserProvider(final UserRepository userRepository) {
        if (userRepository == null) throw new NullPointerException();
        this.userRepository = userRepository;
    }

    public Optional<CurrentUser> getCurrentUser() {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        // UI (session): ο principal είναι ApplicationUserDetails
        if (authentication.getPrincipal() instanceof ApplicationUserDetails userDetails) {
            return Optional.of(new CurrentUser(userDetails.userId(), userDetails.getUsername(), userDetails.role()));
        }
        // REST API (JWT): ο principal έχει μόνο username -> αναζήτηση στη βάση
        return this.userRepository.findByUsername(authentication.getName())
                .map(user -> new CurrentUser(user.getId(), user.getUsername(), user.getRole()));
    }

    public CurrentUser requireCurrentUser() {
        return this.getCurrentUser().orElseThrow(() -> new SecurityException("not authenticated"));
    }

    public long requiredCitizenId() {
        final var currentUser = this.requireCurrentUser();
        if (currentUser.role() != Role.CITIZEN) throw new SecurityException("Citizen role required");
        return currentUser.id();
    }

    public long requiredEmployeeId() {
        final var currentUser = this.requireCurrentUser();
        if (currentUser.role() != Role.EMPLOYEE) throw new SecurityException("Employee role required");
        return currentUser.id();
    }

    public long requiredAdminId() {
        final var currentUser = this.requireCurrentUser();
        if (currentUser.role() != Role.ADMIN) throw new SecurityException("Admin role required");
        return currentUser.id();
    }
}