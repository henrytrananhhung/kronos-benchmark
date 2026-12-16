package com.kronos.benchmark.core.model.configuration;

/** Everything Kronos needs to know about one application, without credentials. See the JSON Schema for the meaning. */
public record ParticipantConfiguration(
        String specVersion,
        Application application,
        ManagementAuth managementAuth,
        ManagementPaths managementPaths,
        MoneySettings money,
        SeedConfiguration seed,
        Operations operations) {

    public ParticipantConfiguration {
        managementPaths = managementPaths == null ? ManagementPaths.STANDARD : managementPaths;
    }

    public record Application(String id, String name, String baseUrl) {
    }
}
