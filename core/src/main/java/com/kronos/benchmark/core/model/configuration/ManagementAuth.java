package com.kronos.benchmark.core.model.configuration;

/** How the management key is sent. The key itself is never part of the configuration. */
public record ManagementAuth(Type type, String header) {

    public enum Type {
        BEARER,
        API_KEY
    }

    public String headerName() {
        return type == Type.BEARER ? "Authorization" : header;
    }

    public String headerValue(String key) {
        return type == Type.BEARER ? "Bearer " + key : key;
    }
}
