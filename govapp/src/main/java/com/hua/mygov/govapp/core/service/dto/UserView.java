package com.hua.mygov.govapp.core.service.dto;

import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import java.time.Instant;

/**
 * UserView (DTO) that includes only information to be exposed.
 * <p>
 * Δεν περιέχει κωδικό, hash κωδικού επιβεβαίωσης ή email: το εξωτερικό σύστημα παίρνει μόνο ό,τι χρειάζεται.
 *
 * @see com.hua.mygov.govapp.core.model.entity.User
 */
public record UserView(
        long id,
        String username,
        Role role,
        UserStatus status,
        Long departmentId,
        String departmentName,
        Instant createdAt
) {}
