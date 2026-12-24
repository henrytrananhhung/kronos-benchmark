package com.kronos.benchmark.portal.run.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.portal.monitoring.model.EvidenceDecision;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.With;

/**
 * Who a run belongs to, and who may read its report. It stays when the report is deleted.
 *
 * @param owner     the owner of the application when the run was started. Null for runs of the command line and runs
 *                  from before there were owners: those belong to the administrators
 * @param startedBy who started it: the owner or an administrator
 * @param deletedAt when an administrator deleted the report, or null. Nothing may write files of this run again
 * @param evidence  whether the run needs infrastructure evidence, decided at its start; null for runs from before
 *                  decision 108 and runs of the command line
 */
public record RunOwnership(
        String owner, String startedBy, Instant startedAt, @With Visibility visibility,
        @With(AccessLevel.PRIVATE) String deletedBy, @With(AccessLevel.PRIVATE) Instant deletedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) EvidenceDecision evidence) {

    public static final RunOwnership NONE = new RunOwnership(null, null, null, Visibility.PRIVATE, null, null, null);

    public RunOwnership {
        visibility = visibility == null ? Visibility.PRIVATE : visibility;
    }

    public static RunOwnership of(String owner, String startedBy, Instant startedAt) {
        return of(owner, startedBy, startedAt, null);
    }

    public static RunOwnership of(String owner, String startedBy, Instant startedAt, EvidenceDecision evidence) {
        return new RunOwnership(owner, startedBy, startedAt, Visibility.PRIVATE, null, null, evidence);
    }

    public RunOwnership deleted(String by, Instant at) {
        return withVisibility(Visibility.PRIVATE).withDeletedBy(by).withDeletedAt(at);
    }
}
