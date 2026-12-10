package com.ecommerce.usermanagement.controller;

/** Versioned URL prefixes. A breaking API change gets a new prefix instead of changing v1. */
public final class ApiPaths {

    /** Prefix for version 1 of the API. */
    public static final String V1 = "/api/v1";
    /** User profile collection. */
    public static final String USERS = V1 + "/users";

    private ApiPaths() {}
}
