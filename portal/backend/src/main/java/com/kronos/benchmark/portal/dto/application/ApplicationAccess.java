package com.kronos.benchmark.portal.dto.application;

import com.kronos.benchmark.portal.model.application.AccessExclusion;
import com.kronos.benchmark.portal.model.application.EveryoneGrant;
import com.kronos.benchmark.portal.model.application.RoleGrant;
import java.util.List;

/**
 * Who may use an application besides its owner and the administrators, for those who manage it (decision 106).
 *
 * @param grants     people with a role of their own
 * @param everyone   the role of every registered participant, or null when it is not shared with all
 * @param excluded   people whose access ended while it was shared with all
 * @param candidates registered participants who could get a role of their own: not the owner, and nobody who has one
 */
public record ApplicationAccess(
        List<RoleGrant> grants, EveryoneGrant everyone,
        List<AccessExclusion> excluded, List<String> candidates) {
}
