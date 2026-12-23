package com.kronos.benchmark.core.model.access;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * What the monitor did with an {@link AccessChangeRequest} of the same id. Either the whole request was refused, or every
 * address has its own outcome.
 *
 * @param refusal  why nothing was tried, or null
 * @param outcomes one per address, in the order of the request
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccessChangeResult(String id, Instant finishedAt, Refusal refusal, List<Outcome> outcomes) {

    public AccessChangeResult {
        outcomes = outcomes == null ? List.of() : List.copyOf(outcomes);
    }

    /** Why a whole request was refused before Google was asked to change anything. */
    public enum Refusal {
        /** Older than ten minutes when the monitor read it. */
        EXPIRED,
        /** The actor is not an administrator of this deployment, or no longer is. */
        NOT_ADMIN,
        /** The deployment lists participants but does not change them ({@code KRONOS_ACCESS_CHANGES}). */
        CHANGES_DISABLED,
        /**
         * {@code access.json} still lists the participants of older versions, so the portal admits those and nobody
         * changes the policy until {@code kronosctl participants-from-iam} has switched (decision 107).
         */
        PARTICIPANTS_IN_ACCESS_FILE,
        /** Empty, more than {@link AccessChangeRequest#MOST} addresses, or not readable. */
        INVALID
    }

    /** What happened to one address. */
    public enum Kind {
        ADDED,
        ALREADY_PRESENT,
        REMOVED,
        NOT_PRESENT,
        /** Administrators are set in the deployment configuration, never here. */
        IS_ADMIN,
        /** The address has entry only through something Kronos does not change, such as a condition. */
        OUTSIDE_KRONOS,
        /** Not in {@code KRONOS_PARTICIPANT_DOMAINS}. */
        DOMAIN_NOT_ALLOWED,
        /** Google refused it; the reason says why. */
        REFUSED
    }

    /**
     * @param reason Google's own words for a refusal, for the administrators only; otherwise null
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Outcome(String email, Kind kind, String reason) {
    }
}
