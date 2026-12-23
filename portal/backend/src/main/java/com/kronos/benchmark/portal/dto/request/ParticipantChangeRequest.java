package com.kronos.benchmark.portal.dto.request;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Participants to add and to remove in one change (decision 107). Together at least one and at most 100.
 *
 * @param add    Google accounts that get entry to Kronos
 * @param remove Google accounts that lose it
 */
public record ParticipantChangeRequest(@Size(max = 100) List<String> add, @Size(max = 100) List<String> remove) {

    public ParticipantChangeRequest {
        add = add == null ? List.of() : List.copyOf(add);
        remove = remove == null ? List.of() : List.copyOf(remove);
    }
}
