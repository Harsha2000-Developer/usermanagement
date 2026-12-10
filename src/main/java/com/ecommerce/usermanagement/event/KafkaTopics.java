package com.ecommerce.usermanagement.event;

/** Kafka topic names this service publishes to or consumes from. */
public final class KafkaTopics {

    /** User profile events, keyed by user ID. */
    public static final String USERS = "users.v1";

    private KafkaTopics() {}
}
