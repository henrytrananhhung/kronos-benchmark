package com.kronos.benchmark.core.model.configuration;

import java.util.Map;

/**
 * How Kronos proves itself at seed, audit and cleanup. The key itself is never part of the configuration. Independent
 * of {@link ApplicationAuth}, which is about the test users at the business APIs.
 */
public record ManagementAuth(Type type, String header) {

    public enum Type {
        /** The key is in the Authorization header, after "Bearer ". */
        BEARER,
        /** The key is in a header that the participant names. */
        API_KEY,
        /** No key. Kronos sends no header for it and needs none. The participant protects the endpoints otherwise. */
        NONE
    }

    /** Whether Kronos needs a key and sends it. */
    public boolean needsKey() {
        return type != Type.NONE;
    }

    /** @return null when no key is sent */
    public String headerName() {
        return switch (type) {
            case BEARER -> "Authorization";
            case API_KEY -> header;
            case NONE -> null;
        };
    }

    /** The header with the key, or nothing when no key is sent. */
    public Map<String, String> headers(String key) {
        return switch (type) {
            case BEARER -> Map.of(headerName(), "Bearer " + key);
            case API_KEY -> Map.of(headerName(), key);
            case NONE -> Map.of();
        };
    }
}
