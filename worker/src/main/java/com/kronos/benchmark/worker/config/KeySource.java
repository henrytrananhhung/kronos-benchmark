package com.kronos.benchmark.worker.config;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;

/** Finds the management key of an application. It is asked only for a configuration that needs a key. */
@FunctionalInterface
public interface KeySource {

    /** Fails with a reason for people when there is no key. */
    ManagementKey find(ParticipantConfiguration.Application application);
}
