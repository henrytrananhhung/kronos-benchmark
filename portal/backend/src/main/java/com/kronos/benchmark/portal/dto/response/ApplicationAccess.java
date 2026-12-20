package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.portal.model.ApplicationOwner;
import java.util.List;

/**
 * Who may run an application besides its owner and the administrators, for the owner.
 *
 * @param sharedWith who has access today
 * @param candidates registered participants who could get it: not the owner, and nobody who has it already
 */
public record ApplicationAccess(List<ApplicationOwner.Access> sharedWith, List<String> candidates) {
}
