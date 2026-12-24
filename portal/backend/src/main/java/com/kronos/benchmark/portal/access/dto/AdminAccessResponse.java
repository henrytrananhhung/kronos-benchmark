package com.kronos.benchmark.portal.access.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;
import com.kronos.benchmark.portal.access.ParticipantDirectory.Freshness;
import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;
import java.time.Instant;
import java.util.List;

/**
 * Who may enter Kronos, for the administrators' access page (decision 107).
 *
 * @param mode          {@code LOCAL}: there are no participants, and nothing below is filled in
 * @param source        where the portal takes the participants from now
 * @param admins        set in the deployment configuration, never here
 * @param policy        what the monitor last read, or null when it has read nothing yet
 * @param participants  everybody who has entry as a participant or is being given it
 * @param pending       changes that the monitor has not answered yet
 * @param recent        the last answers, newest first
 * @param mayChange     whether a change can be asked for now
 * @param whyNot        why not, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminAccessResponse(
        AuthMode mode, Source source, List<String> admins, Policy policy, List<Participant> participants,
        List<AccessChangeRequest> pending, List<AccessChangeResult> recent, boolean mayChange, String whyNot) {

    /**
     * @param readAt            when the monitor read the IAP policy
     * @param freshness         how far the portal trusts it
     * @param monitorSeenAt     the last sign of life of the monitor's access task, or null
     * @param changesEnabled    false: the deployment only lists participants
     * @param domains           whose accounts may be participants
     * @param outside           other holders of the entry role, which Kronos neither admits nor changes
     * @param otherRoles        roles that somebody set on the policy outside Kronos
     * @param changedOutsideAt  when the policy last changed without Kronos, or null
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Policy(
            Instant readAt, Freshness freshness, Instant monitorSeenAt, boolean changesEnabled, List<String> domains,
            List<String> outside, List<String> otherRoles, Instant changedOutsideAt) {
    }

    /**
     * {@code IAP_POLICY}: the participants the monitor read from Google Cloud. {@code ACCESS_FILE}: until the switch,
     * the list of older versions in {@code access.json}; nobody changes them through Kronos then.
     */
    public enum Source { IAP_POLICY, ACCESS_FILE }

    /** {@code GRANTED}, {@code ADDING} (asked, not done yet) or {@code REMOVING} (refused by the portal already). */
    public enum Status { GRANTED, ADDING, REMOVING }

    /**
     * @param addedAt when Kronos added this person, if within the last ten minutes: IAP may still refuse them for a few
     *                minutes then
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Participant(String email, Status status, Instant addedAt) {
    }
}
