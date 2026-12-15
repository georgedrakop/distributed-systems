package com.hua.mygov.govapp.controller.rest.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @see com.hua.mygov.govapp.controller.rest.UserAuthResource
 */
public record LoginRequest(
        @Schema(description = "Username ή email", example = "maria")
        @NotBlank @Size(max = 254) String usernameOrEmail,
        @Schema(description = "Κωδικός πρόσβασης")
        @NotBlank @Size(max = 72) String password
) {
    @Override
    public String toString() {
        return "LoginRequest[usernameOrEmail=" + this.usernameOrEmail + "]"; // ποτέ ο κωδικός στα logs
    }
}
