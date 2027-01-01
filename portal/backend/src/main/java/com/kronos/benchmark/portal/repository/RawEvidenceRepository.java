package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.model.run.ArchivedEvidence;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** The VM's notes about raw files in Cloud Storage, and the requests to bring them back (decision 120). */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class RawEvidenceRepository {

    private final DataLayout data;

    /** Empty for every run whose raw files were never copied, so always on one computer. */
    public Optional<ArchivedEvidence> find(String runId) {
        return JsonFiles.find(data.archivedEvidence(runId), ArchivedEvidence.class);
    }

    public boolean isOnDisk(String runId, ArchivedEvidence archived) {
        return archived.files().stream().allMatch(file -> Files.isRegularFile(data.run(runId).resolve(file.path())));
    }

    /** Asking again renews the request: the VM forgets one that nobody has renewed for a while. */
    public void ask(String runId, Instant now) {
        Path request = data.evidenceRequest(runId);
        try {
            Files.createDirectories(request.getParent());
            // Not through a temporary file: the VM looks at every name in this folder.
            Files.writeString(request, now.toString());
        } catch (IOException e) {
            throw new KronosException("Cannot write " + request, e);
        }
    }

    public boolean isAsked(String runId) {
        return Files.exists(data.evidenceRequest(runId));
    }

    public void takeBack(String runId) {
        JsonFiles.delete(data.evidenceRequest(runId));
    }
}
