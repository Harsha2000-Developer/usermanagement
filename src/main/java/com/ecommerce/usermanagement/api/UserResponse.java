package com.ecommerce.usermanagement.api;

import com.ecommerce.usermanagement.domain.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * A profile as returned by the API.
 *
 * @param id user ID (the login's subject)
 * @param name display name
 * @param email email address
 * @param createdAt creation time
 * @param updatedAt last change time
 */
@Schema(name = "User")
public record UserResponse(UUID id, String name, String email, Instant createdAt, Instant updatedAt) {

    /**
     * Maps an entity to its API form.
     *
     * @param user the entity
     * @return the response body
     */
    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
