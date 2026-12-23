package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.portal.model.ApplicationOwner;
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
        List<ApplicationOwner.Grant> grants, ApplicationOwner.Everyone everyone,
        List<ApplicationOwner.Exclusion> excluded, List<String> candidates) {

    public static ApplicationAccess of(ApplicationOwner owner, List<String> candidates) {
        return new ApplicationAccess(owner.grants(), owner.everyone(), owner.excluded(), candidates);
    }
}
