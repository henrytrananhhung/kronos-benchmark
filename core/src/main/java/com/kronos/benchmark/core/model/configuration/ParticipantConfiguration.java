package com.kronos.benchmark.core.model.configuration;

import java.util.Map;

/**
 * Everything Kronos needs to know about one application, without credentials. See the JSON Schema for the meaning.
 * Only an unfinished configuration has parts that are null, and it never reaches a benchmark.
 */
public record ParticipantConfiguration(
        String specVersion,
        Application application,
        ApplicationAuth applicationAuth,
        ManagementAuth managementAuth,
        ManagementPaths managementPaths,
        MoneySettings money,
        SeedConfiguration seed,
        Operations operations) {

    public ParticipantConfiguration {
        managementPaths = managementPaths == null ? ManagementPaths.STANDARD : managementPaths;
        operations = operations == null ? new Operations(Map.of()) : operations;
    }

    /** Whether the test users log in with headers from the Seed answer. True when the configuration does not say. */
    public boolean needsLogin() {
        return applicationAuth == null || applicationAuth.type() != ApplicationAuth.Type.NONE;
    }

    public record Application(String id, String name, String baseUrl) {
    }
}
