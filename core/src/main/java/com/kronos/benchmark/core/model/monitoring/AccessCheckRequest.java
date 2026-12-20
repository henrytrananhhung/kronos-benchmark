package com.kronos.benchmark.core.model.monitoring;

/** Asks the monitor whether it may read these resources. Written only for an approved project. */
public record AccessCheckRequest(String token, MonitoringTarget target) {
}
