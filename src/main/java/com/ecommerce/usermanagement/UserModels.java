package com.ecommerce.usermanagement;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.UUID;

final class UserModels {
    private UserModels() {}

    record UserInput(@NotBlank @Size(max = 120) String name,
                     @NotBlank @Email @Size(max = 254) String email) {
        UserInput {
            if (name != null) {
                name = name.strip();
            }
            if (email != null) {
                email = email.strip().toLowerCase(Locale.ROOT);
            }
        }
    }
    record User(UUID id, String name, String email) {}
}
