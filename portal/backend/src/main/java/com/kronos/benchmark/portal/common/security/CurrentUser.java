package com.kronos.benchmark.portal.common.security;

/**
 * The person behind a request. {@code IdentityFilter} sets it on every request that reaches a controller.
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
}
