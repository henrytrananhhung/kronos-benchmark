package com.kronos.benchmark.portal.security;

/**
 * What a person may do with a run, as {@link RunAccess} decides.
 *
 * @param report     the whole report and the infrastructure with resource names, of every run of the application
 * @param sharedCopy the reduced copy that the owner published for everybody, without names or setup
 * @param status     progress and state; also for who started an unfinished run and has no role any more
 * @param control    stop and clean up: the owner and administrators every run, everybody else only unfinished runs
 *                   that this person started
 * @param manage     owner-level: sharing of the report, evidence, collecting the measurements again
 * @param admin      only administrators: delete the report
 */
public record RunRights(
        boolean report, boolean sharedCopy, boolean status, boolean control, boolean manage, boolean admin) {

    static final RunRights ADMIN = new RunRights(true, true, true, true, true, true);

    /** Whether the run exists for this person at all. */
    public boolean readable() {
        return report || status || sharedCopy;
    }
}
