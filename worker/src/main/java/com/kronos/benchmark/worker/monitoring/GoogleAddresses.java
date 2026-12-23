package com.kronos.benchmark.worker.monitoring;

import java.util.Map;

/**
 * The only hosts that the monitor talks to. A stand-in for all of them can be named for tests without Google Cloud; a
 * deployment never does, and its check refuses it.
 */
public record GoogleAddresses(String metadata, String monitoring, String run, String sqlAdmin, String iap, String redis) {

    static final String STAND_IN = "KRONOS_GOOGLE_STAND_IN";
    private static final GoogleAddresses REAL = new GoogleAddresses("http://169.254.169.254",
            "https://monitoring.googleapis.com", "https://run.googleapis.com", "https://sqladmin.googleapis.com",
            "https://iap.googleapis.com", "https://redis.googleapis.com");

    public static GoogleAddresses from(Map<String, String> variables) {
        String other = variables.getOrDefault(STAND_IN, "");
        return other.isBlank() ? REAL : new GoogleAddresses(other, other, other, other, other, other);
    }
}
