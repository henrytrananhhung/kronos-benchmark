package com.kronos.benchmark.portal.dto.integration;

/** A published example configuration with a matching seed answer, both as JSON text. */
public record ExampleResponse(String id, String name, String configuration, String seedResponse) {
}
