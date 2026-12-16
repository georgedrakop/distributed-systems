package com.hua.mygov.govapp.controller.rest.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * @see com.hua.mygov.govapp.controller.rest.ClientAuthResource
 */
public record ClientTokenResponse(
        @Schema(description = "JWT για το header Authorization") String accessToken,
        @Schema(example = "Bearer") String tokenType,
        @Schema(description = "Διάρκεια ζωής σε δευτερόλεπτα", example = "3600") long expiresIn
) {}
