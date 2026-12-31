package com.kronos.benchmark.portal.dto.monitoring;

import com.kronos.benchmark.core.model.monitoring.ResourceType;
import java.util.List;

/**
 * How far the monitoring of one kind of resource is.
 *
 * @param required whether official benchmarks need it (decision 108)
 * @param problems what to correct, in sentences. For an optional kind they stop nothing
 */
public record ComponentStatus(ResourceType type, boolean required, State state, List<String> problems) {

    public enum State {
        NOT_CONFIGURED,
        /** Named, but there is no valid access check of it. */
        NOT_CHECKED,
        READY,
        ACCESS_DENIED,
        /** A wrong name, or a resource that serves the application and is not named. */
        MISCONFIGURED,
        /** Google gave no answer that can be used, for example because an API is disabled. */
        UNAVAILABLE
    }

    public ComponentStatus {
        problems = List.copyOf(problems);
    }
}
