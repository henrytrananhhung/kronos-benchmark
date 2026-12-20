package com.kronos.benchmark.core.model.monitoring;

/** @param region only for types that need one, otherwise null */
public record MonitoredResource(ResourceType type, String name, String region) {
}
