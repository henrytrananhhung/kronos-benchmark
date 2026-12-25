package com.kronos.benchmark.portal.common.repository;

import com.kronos.benchmark.core.storage.DataLayout;

/** The real audit for tests of other packages. */
public final class TestAudit {

    private TestAudit() {
    }

    public static AuditRepository in(DataLayout data) {
        return new AuditRepository(data);
    }
}
