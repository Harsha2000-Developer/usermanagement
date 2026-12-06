package com.ecommerce.usermanagement.events;

/** Kafka topic names this service publishes to or consumes from. */
public final class Topics {

    /** User profile events, keyed by user ID. */
    public static final String USERS = "users.v1";

    private Topics() {}
}
