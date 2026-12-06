package com.ecommerce.usermanagement.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body for creating or updating a profile.
 *
 * @param name display name, 1 to 120 characters after trimming
 * @param email email address; stored lower-case
 */
@Schema(name = "UserRequest")
public record UserRequest(
        @Schema(example = "Ada Lovelace") @NotBlank @Size(max = 120) String name,
        @Schema(example = "ada@example.test") @NotBlank @Email @Size(max = 254) String email) {}
