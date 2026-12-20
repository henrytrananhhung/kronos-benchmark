package com.kronos.benchmark.portal.security;

/**
 * The person behind a request. {@link IdentityFilter} sets it on every request that reaches a controller.
 *
 * @param email the Google account, in lower case; {@code local} without login
 * @param admin whether the person administers this deployment
 */
public record CurrentUser(String email, boolean admin) {

    /** The name of the request attribute. */
    public static final String ATTRIBUTE = "kronos.currentUser";

    /** Locally there is no login: the one person on this computer administers everything. */
    public static final CurrentUser LOCAL = new CurrentUser("local", true);

    /**
     * Whether the person may change, use and delete something with this owner.
     *
     * @param owner null when nobody is known as the owner, which leaves it to the administrators
     */
    public boolean manages(String owner) {
        return admin || email.equals(owner);
    }

    /**
     * Whether the person may follow, stop and clean up a run, and read its whole report and evidence: who manages its
     * application's owner, and who started it. The last stays true after the owner has ended a shared access.
     *
     * @param startedBy null for runs of the command line
     */
    public boolean managesRun(String owner, String startedBy) {
        return manages(owner) || email.equals(startedBy);
    }
}
