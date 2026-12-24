package com.kronos.benchmark.portal.application.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.With;

/**
 * Who created an application, and who else may use it in which role (decision 106). It stays after the application is
 * deleted, so its ID stays reserved; all sharing then ends.
 *
 * <p>Files written before decision 106 have {@code sharedWith}: each of those people is read as a {@link
 * ApplicationRole#RUNNER}, and the file is written again as {@code grants}. An older portal therefore finds no
 * {@code sharedWith} in a new file and gives nobody access through sharing: it fails closed.
 *
 * @param owner    the Google account, or {@code local}
 * @param grants   people with a role of their own, at most one entry each
 * @param everyone the role of every registered participant, now and in future, or null when it is not shared with all
 * @param excluded people whose access the owner ended while it was shared with all. A direct grant ends the exclusion;
 *                 ending the sharing with all keeps it
 */
public record ApplicationOwner(
        String owner, Instant createdAt, @With(AccessLevel.PRIVATE) List<Grant> grants,
        @With(AccessLevel.PRIVATE) Everyone everyone, @With(AccessLevel.PRIVATE) List<Exclusion> excluded) {

    public ApplicationOwner {
        grants = grants == null ? List.of() : List.copyOf(grants);
        excluded = excluded == null ? List.of() : List.copyOf(excluded);
    }

    public ApplicationOwner(String owner, Instant createdAt) {
        this(owner, createdAt, List.of(), null, List.of());
    }

    /** Reads files of both formats, see the class comment. */
    @JsonCreator
    static ApplicationOwner read(
            @JsonProperty("owner") String owner, @JsonProperty("createdAt") Instant createdAt,
            @JsonProperty("grants") List<Grant> grants, @JsonProperty("everyone") Everyone everyone,
            @JsonProperty("excluded") List<Exclusion> excluded, @JsonProperty("sharedWith") List<Access> legacy) {
        List<Grant> all = new ArrayList<>(grants == null ? List.of() : grants);
        for (Access access : legacy == null ? List.<Access>of() : legacy) {
            if (all.stream().noneMatch(grant -> grant.email().equals(access.email()))) {
                all.add(new Grant(access.email(), ApplicationRole.RUNNER, access.grantedAt(), null));
            }
        }
        return new ApplicationOwner(owner, createdAt, all, everyone, excluded);
    }

    /** The role of this person: owner, or the higher of a direct grant and the sharing with all. Empty for nobody. */
    public Optional<ApplicationRole> roleOf(String email) {
        if (email.equals(owner)) {
            return Optional.of(ApplicationRole.OWNER);
        }
        ApplicationRole direct = grant(email).map(Grant::role).orElse(null);
        ApplicationRole all = everyone != null && !isExcluded(email) ? everyone.role() : null;
        return Optional.ofNullable(ApplicationRole.higher(direct, all));
    }

    public Optional<Grant> grant(String email) {
        return grants.stream().filter(grant -> grant.email().equals(email)).findFirst();
    }

    public boolean isExcluded(String email) {
        return excluded.stream().anyMatch(exclusion -> exclusion.email().equals(email));
    }

    /** Gives or changes the role of one person, and ends an exclusion of that person. */
    public ApplicationOwner granted(String email, ApplicationRole role, Instant at, String by) {
        List<Grant> changed = new ArrayList<>(grants.stream().filter(grant -> !grant.email().equals(email)).toList());
        changed.add(new Grant(email, role, at, by));
        return withGrants(changed).withExcluded(withoutExclusion(email));
    }

    /**
     * Ends the access of one person: the direct grant goes, and while the application is shared with all, the person is
     * excluded from that too (decision D13).
     */
    public ApplicationOwner revoked(String email, Instant at, String by) {
        List<Exclusion> exclusions = new ArrayList<>(excluded);
        if (everyone != null && !isExcluded(email)) {
            exclusions.add(new Exclusion(email, at, by));
        }
        return withGrants(grants.stream().filter(grant -> !grant.email().equals(email)).toList())
                .withExcluded(exclusions);
    }

    public ApplicationOwner sharedWithEveryone(ApplicationRole role, Instant at, String by) {
        return withEveryone(new Everyone(role, at, by));
    }

    /** The exclusions stay, so that turning the sharing with all on again does not let them back in. */
    public ApplicationOwner notSharedWithEveryone() {
        return withEveryone(null);
    }

    /** After the application was deleted: only the owner remains, so its ID stays reserved. */
    public ApplicationOwner withoutSharing() {
        return new ApplicationOwner(owner, createdAt);
    }

    public boolean isShared() {
        return !grants.isEmpty() || everyone != null;
    }

    private List<Exclusion> withoutExclusion(String email) {
        return excluded.stream().filter(exclusion -> !exclusion.email().equals(email)).toList();
    }

    /**
     * @param email     a registered participant, in lower case
     * @param role      {@link ApplicationRole#RUNNER} or {@link ApplicationRole#VIEWER}
     * @param grantedBy who gave it, or null for a grant from before decision 106
     */
    public record Grant(String email, ApplicationRole role, Instant grantedAt, String grantedBy) {
    }

    /** The role of every registered participant, including those registered later. */
    public record Everyone(ApplicationRole role, Instant grantedAt, String grantedBy) {
    }

    public record Exclusion(String email, Instant excludedAt, String excludedBy) {
    }

    /** The format before decision 106, only read. */
    record Access(String email, Instant grantedAt) {
    }
}
