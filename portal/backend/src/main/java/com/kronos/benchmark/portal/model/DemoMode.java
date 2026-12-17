package com.kronos.benchmark.portal.model;

/** The demo applications: how the local mock answers, and the published example that describes it. */
public enum DemoMode {

    SYNCHRONOUS("demo", "Demo: Kronos mock", "standard-seed", null),
    ASYNCHRONOUS("demo-async", "Demo: Kronos mock, asynchronous", "mock-async", "mock-async"),
    HYBRID("demo-hybrid", "Demo: Kronos mock, hybrid", "mock-hybrid", "mock-hybrid");

    private final String id;
    private final String displayName;
    private final String example;
    private final String service;

    /** @param service name in compose.yaml of a mock that does not start by itself, or null */
    DemoMode(String id, String displayName, String example, String service) {
        this.id = id;
        this.displayName = displayName;
        this.example = example;
        this.service = service;
    }

    /** The application ID of this demo. */
    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** The published configuration, which also has the address of the mock. */
    public String example() {
        return example;
    }

    /** How to start the mock of this demo, or null when it always runs. The portal itself cannot start or call it. */
    public String startCommand() {
        return service == null ? null : "docker compose --profile async up -d --wait " + service;
    }
}
