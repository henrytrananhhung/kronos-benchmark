package com.kronos.benchmark.portal.model;

import java.time.Instant;

/**
 * Who a run belongs to, and who may read its report. It stays when the report is deleted.
 *
 * @param owner     the owner of the application when the run was started. Null for runs of the command line and runs
 *                  from before there were owners: those belong to the administrators
 * @param startedBy who started it: the owner or an administrator
 * @param deletedAt when an administrator deleted the report, or null. Nothing may write files of this run again
 */
public record RunOwnership(
        String owner, String startedBy, Instant startedAt, Visibility visibility, String deletedBy, Instant deletedAt) {

    public static final RunOwnership NONE = new RunOwnership(null, null, null, Visibility.PRIVATE, null, null);

    public RunOwnership {
        visibility = visibility == null ? Visibility.PRIVATE : visibility;
    }

    public static RunOwnership of(String owner, String startedBy, Instant startedAt) {
        return new RunOwnership(owner, startedBy, startedAt, Visibility.PRIVATE, null, null);
    }

    public RunOwnership with(Visibility chosen) {
        return new RunOwnership(owner, startedBy, startedAt, chosen, deletedBy, deletedAt);
    }

    public RunOwnership deleted(String by, Instant at) {
        return new RunOwnership(owner, startedBy, startedAt, Visibility.PRIVATE, by, at);
    }
}
