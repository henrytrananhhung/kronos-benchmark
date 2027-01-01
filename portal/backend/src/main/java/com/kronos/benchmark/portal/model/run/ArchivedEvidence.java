package com.kronos.benchmark.portal.model.run;

import java.time.Instant;
import java.util.List;

/**
 * What the VM has noted about the raw files of a finished run that it copied to Cloud Storage (decision 120).
 *
 * @param files     every raw file of the run. Empty when the copy has failed: then all of them are still on the disk
 * @param keptUntil from then on the VM may remove them from the disk, or null when it never does
 * @param problem   why the VM's last attempt has failed, as a sentence, or null
 * @param problemAt when that was
 */
public record ArchivedEvidence(List<RawFile> files, Instant keptUntil, String problem, Instant problemAt) {

    public ArchivedEvidence {
        files = files == null ? List.of() : List.copyOf(files);
    }

    /** @param path inside the folder of the run, such as {@code executions/trial/records.txt} */
    public record RawFile(String path) {
    }
}
