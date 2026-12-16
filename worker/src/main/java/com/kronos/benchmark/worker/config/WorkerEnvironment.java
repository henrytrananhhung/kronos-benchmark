package com.kronos.benchmark.worker.config;

import com.kronos.benchmark.core.storage.DataLayout;
import java.nio.file.Path;
import java.util.Map;

/**
 * Where the worker finds its folders. Set by the container image.
 *
 * @param data                shared volume for state and results, never for credentials
 * @param secretsDirectory    management keys that were entered in the portal. Read only
 * @param runtimeDirectory    protected memory for login data and prepared requests
 * @param allowPrivateTargets whether applications in a private network may be tested. Only for local development
 */
public record WorkerEnvironment(
        DataLayout data, Path secretsDirectory, Path runtimeDirectory, Path k6Directory,
        boolean allowPrivateTargets) {

    public static WorkerEnvironment from(Map<String, String> variables) {
        return new WorkerEnvironment(
                new DataLayout(Path.of(variables.getOrDefault("KRONOS_DATA_DIR", "/data"))),
                Path.of(variables.getOrDefault("KRONOS_SECRETS_DIR", "/secrets")),
                Path.of(variables.getOrDefault("KRONOS_RUNTIME_DIR", "/run/kronos")),
                Path.of(variables.getOrDefault("KRONOS_K6_DIR", "/opt/kronos/k6")),
                Boolean.parseBoolean(variables.getOrDefault("KRONOS_ALLOW_PRIVATE_TARGETS", "false")));
    }

    public Path stateDirectory() {
        return data.state();
    }

    public Path runsDirectory() {
        return data.runs();
    }
}
