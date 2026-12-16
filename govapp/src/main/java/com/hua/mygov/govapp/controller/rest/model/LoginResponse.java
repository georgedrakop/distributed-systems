package com.hua.mygov.govapp.controller.rest.model;

import com.hua.mygov.govapp.core.model.enums.Role;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * @see com.hua.mygov.govapp.controller.rest.UserAuthResource
 */
public record LoginResponse(
        @Schema(description = "JWT για το header Authorization") String accessToken,
        @Schema(example = "Bearer") String tokenType,
        @Schema(description = "Διάρκεια ζωής σε δευτερόλεπτα", example = "3600") long expiresIn,
        long userId,
        Role role
) {}
