package com.kronos.benchmark.core.model.access;

import java.time.Instant;
import java.util.List;

/**
 * A change of who may enter Kronos as a participant, written by the portal for the monitor (decision 107). The monitor
 * checks the actor again against the administrators of the deployment, and refuses a request older than ten minutes.
 *
 * @param id          also the file name: letters, digits and dashes
 * @param actor       the administrator who asked, from the verified sign-in
 * @param requestedAt when the portal wrote it
 * @param add         Google accounts that get the entry role, lower case
 * @param remove      Google accounts that lose it, lower case
 */
public record AccessChangeRequest(String id, String actor, Instant requestedAt, List<String> add, List<String> remove) {

    /** The most addresses in one change, added and removed together. */
    public static final int MOST = 100;

    public AccessChangeRequest {
        add = add == null ? List.of() : List.copyOf(add);
        remove = remove == null ? List.of() : List.copyOf(remove);
    }
}
