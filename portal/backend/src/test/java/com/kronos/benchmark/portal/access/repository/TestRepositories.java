package com.kronos.benchmark.portal.access.repository;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.portal.common.config.PortalProperties;

/** Real repositories for tests of other packages. */
public final class TestRepositories {

    private TestRepositories() {
    }

    public static AccessRepository access(PortalProperties properties) {
        return new AccessRepository(properties);
    }

    public static ParticipantDirectory participants(DataLayout data) {
        return new ParticipantDirectory(data);
    }

    public static StopRepository stops(DataLayout data) {
        return new StopRepository(data);
    }
}
