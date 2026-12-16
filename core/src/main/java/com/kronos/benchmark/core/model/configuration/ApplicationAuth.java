package com.kronos.benchmark.core.model.configuration;

/**
 * How the test users log in at the business APIs. Independent of {@link ManagementAuth}, which always protects seed,
 * audit and cleanup.
 */
public record ApplicationAuth(Type type) {

    public enum Type {
        /** The Seed answer has login headers for every user. The default of a configuration without this part. */
        LOGIN_HEADERS,
        /** The business APIs need no login. Kronos sends no login header and needs no credentialsExpireAt. */
        NONE
    }
}
