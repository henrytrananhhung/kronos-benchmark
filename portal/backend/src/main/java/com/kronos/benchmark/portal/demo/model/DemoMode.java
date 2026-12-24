package com.kronos.benchmark.portal.demo.model;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The demo applications: how the local mock answers, and the published example that describes it. */
@Getter
@RequiredArgsConstructor
public enum DemoMode {

    SYNCHRONOUS("demo", "Demo: Kronos mock", "standard-seed", null),
    ASYNCHRONOUS("demo-async", "Demo: Kronos mock, asynchronous", "mock-async", "mock-async"),
    HYBRID("demo-hybrid", "Demo: Kronos mock, hybrid", "mock-hybrid", "mock-hybrid");

    /** The application ID of this demo. */
    private final String id;
    private final String displayName;
    /** The published configuration, which also has the address of the mock. */
    private final String example;
    /** Name in compose.yaml of a mock that does not start by itself, or null. */
    @Getter(AccessLevel.NONE)
    private final String service;

    /** How to start the mock of this demo, or null when it always runs. The portal itself cannot start or call it. */
    public String startCommand() {
        return service == null ? null : "docker compose --profile async up -d --wait " + service;
    }
}
