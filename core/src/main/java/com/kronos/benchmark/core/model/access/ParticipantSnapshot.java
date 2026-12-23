package com.kronos.benchmark.core.model.access;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * Who may enter Kronos as a participant, as the monitor last read it from the IAP policy of the portal (decision 107). The
 * portal admits a participant only while this is fresh enough.
 *
 * @param readAt           when the policy was read
 * @param etag             of the policy that was read
 * @param changesEnabled   whether the monitor changes the policy, or only reads it
 * @param domains          the domains whose accounts may be participants
 * @param participants     accounts with the entry role of their own, without administrators, lower case, sorted
 * @param outside          other holders of the entry role that Kronos neither admits nor changes: groups, domains,
 *                         service accounts, accounts of other domains, and conditional grants
 * @param otherRoles       roles other than the entry role on the policy, which somebody set outside Kronos
 * @param changedOutsideAt when the monitor last saw the policy change without a request of Kronos, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ParticipantSnapshot(
        Instant readAt, String etag, boolean changesEnabled, List<String> domains, List<String> participants,
        List<String> outside, List<String> otherRoles, Instant changedOutsideAt) {

    public ParticipantSnapshot {
        domains = domains == null ? List.of() : List.copyOf(domains);
        participants = participants == null ? List.of() : List.copyOf(participants);
        outside = outside == null ? List.of() : List.copyOf(outside);
        otherRoles = otherRoles == null ? List.of() : List.copyOf(otherRoles);
    }
}
