package com.kronos.benchmark.portal.model;

import java.time.Instant;
import java.util.List;

/**
 * Who created an application, and whom the owner lets run it. It stays after the application is deleted, so its ID stays
 * reserved; the access then ends.
 *
 * @param owner      the Google account, or {@code local}
 * @param sharedWith registered participants who may open the application and start runs of it, but not change it. Files
 *                   from before sharing have none
 */
public record ApplicationOwner(String owner, Instant createdAt, List<Access> sharedWith) {

    public ApplicationOwner {
        sharedWith = sharedWith == null ? List.of() : List.copyOf(sharedWith);
    }

    public ApplicationOwner(String owner, Instant createdAt) {
        this(owner, createdAt, List.of());
    }

    /** Whether this person may use the application without owning it. */
    public boolean isSharedWith(String email) {
        return sharedWith.stream().anyMatch(access -> access.email().equals(email));
    }

    public ApplicationOwner with(List<Access> changed) {
        return new ApplicationOwner(owner, createdAt, changed);
    }

    /** @param email a registered participant, in lower case */
    public record Access(String email, Instant grantedAt) {
    }
}
