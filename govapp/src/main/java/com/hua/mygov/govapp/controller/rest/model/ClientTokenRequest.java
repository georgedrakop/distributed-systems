package com.hua.mygov.govapp.controller.rest.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @see com.hua.mygov.govapp.controller.rest.ClientAuthResource
 */
public record ClientTokenRequest(
        @Schema(description = "Όνομα του integration client", example = "client01")
        @NotBlank @Size(max = 100) String clientId,
        @Schema(description = "Secret του client (32 έως 72 χαρακτήρες)")
        @NotBlank @Size(max = 72) String clientSecret
) {
    @Override
    public String toString() {
        return "ClientTokenRequest[clientId=" + this.clientId + "]"; // ποτέ το secret στα logs
    }
}
