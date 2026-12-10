package com.ecommerce.usermanagement.event.outgoing;

import java.util.UUID;

/**
 * Payloads published on {@code users.v1}.
 *
 * <p>Events carry only what consumers need: the user ID and display name. Email addresses are
 * personal data and stay inside this service.
 */
public final class UserEvents {

    /** Event type for {@link UserRegistered}. */
    public static final String REGISTERED = "com.ecommerce.users.UserRegistered";
    /** Event type for {@link UserUpdated}. */
    public static final String UPDATED = "com.ecommerce.users.UserUpdated";

    private UserEvents() {}

    /**
     * A profile was created.
     *
     * @param userId the new user's ID
     * @param name display name
     */
    public record UserRegistered(UUID userId, String name) {}

    /**
     * A profile changed.
     *
     * @param userId the user's ID
     * @param name current display name
     */
    public record UserUpdated(UUID userId, String name) {}
}
