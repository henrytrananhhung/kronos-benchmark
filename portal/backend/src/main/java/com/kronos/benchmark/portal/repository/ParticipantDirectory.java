package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.access.AccessAuditEntry;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

/**
 * Who may enter as a participant, as the monitor last read it from the IAP policy, and the changes that administrators
 * ask the monitor for (decision 107). The portal writes only requests; everything else here is the monitor's.
 */
@Repository
public class ParticipantDirectory {

    private static final Logger LOG = LoggerFactory.getLogger(ParticipantDirectory.class);
    /** Up to this age everything is allowed. */
    public static final Duration FRESH = Duration.ofMinutes(5);
    /** Up to this age participants still enter; administrators change nothing. Older: participants are refused. */
    public static final Duration USABLE = Duration.ofMinutes(15);
    private static final String JSON = ".json";

    private final DataLayout data;
    private Loaded loaded = new Loaded(null, -1, null);

    public ParticipantDirectory(DataLayout data) {
        this.data = data;
    }

    /** How far the portal may trust the snapshot. */
    public enum Freshness {
        FRESH, STALE, OLD, MISSING;

        /** Whether participants are admitted by it. */
        public boolean admitsParticipants() {
            return this == FRESH || this == STALE;
        }
    }

    /** The last snapshot, read again when the file changes. Empty when it is missing or unreadable. */
    public synchronized Optional<ParticipantSnapshot> snapshot() {
        Path file = data.participants();
        FileTime modified;
        long size;
        try {
            modified = Files.getLastModifiedTime(file);
            size = Files.size(file);
        } catch (IOException e) {
            loaded = new Loaded(null, -1, null);
            return Optional.empty();
        }
        if (!modified.equals(loaded.modified) || size != loaded.size) {
            ParticipantSnapshot snapshot = null;
            try {
                snapshot = JsonFiles.read(file, ParticipantSnapshot.class);
            } catch (KronosException e) {
                LOG.warn("The participants written by the monitor cannot be read, so no participant can sign in");
            }
            loaded = new Loaded(modified, size, snapshot);
        }
        return Optional.ofNullable(loaded.snapshot);
    }

    public Freshness freshness(Instant now) {
        Optional<ParticipantSnapshot> snapshot = snapshot();
        if (snapshot.isEmpty() || snapshot.get().readAt() == null) {
            return Freshness.MISSING;
        }
        Duration age = Duration.between(snapshot.get().readAt(), now);
        return age.compareTo(FRESH) <= 0 ? Freshness.FRESH
                : age.compareTo(USABLE) <= 0 ? Freshness.STALE : Freshness.OLD;
    }

    /** The access task's own sign of life, or empty. */
    public Optional<Instant> heartbeat() {
        return read(data.accessHeartbeat(), Heartbeat.class).map(Heartbeat::updatedAt);
    }

    /** Whether a request that the monitor has not answered yet removes this person: the portal refuses them at once. */
    public boolean removalPending(String email) {
        return pending().stream().anyMatch(request -> request.remove().contains(email));
    }

    public void submit(AccessChangeRequest request) {
        JsonFiles.write(data.accessRequest(request.id()), request);
    }

    public Optional<AccessChangeResult> result(String id) {
        return read(data.accessChange(id), AccessChangeResult.class);
    }

    public Optional<AccessChangeRequest> request(String id) {
        return read(data.accessRequest(id), AccessChangeRequest.class);
    }

    /** Requests without an answer, oldest first. */
    public List<AccessChangeRequest> pending() {
        return names(data.accessRequests()).stream().filter(id -> Files.notExists(data.accessChange(id)))
                .map(this::request).flatMap(Optional::stream).toList();
    }

    /** Answers, newest first, at most this many. A request whose answer was read is deleted: the answer stays. */
    public List<AccessChangeResult> results(int most) {
        List<String> ids = new ArrayList<>(names(data.accessChanges()));
        ids.sort(null);
        Collections.reverse(ids);
        List<AccessChangeResult> results = new ArrayList<>();
        for (String id : ids.subList(0, Math.min(most, ids.size()))) {
            result(id).ifPresent(results::add);
        }
        return results;
    }

    /** Deletes requests that the monitor has answered. */
    public void forgetAnswered() {
        for (String id : names(data.accessRequests())) {
            if (Files.exists(data.accessChange(id))) {
                try {
                    Files.deleteIfExists(data.accessRequest(id));
                } catch (IOException e) {
                    LOG.warn("Cannot delete the answered access request {}", id);
                }
            }
        }
    }

    /** The monitor's audit for this month. Unreadable lines are left out. */
    public List<AccessAuditEntry> audit(YearMonth month) {
        Path file = data.accessAudit(month);
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try (Stream<String> lines = Files.lines(file)) {
            return lines.map(ParticipantDirectory::entry).flatMap(Optional::stream).toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read the access audit", e);
        }
    }

    private static Optional<AccessAuditEntry> entry(String line) {
        try {
            return Optional.of(JsonMappers.standard().readValue(line, AccessAuditEntry.class));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static <T> Optional<T> read(Path file, Class<T> type) {
        try {
            return Files.isRegularFile(file) ? Optional.of(JsonFiles.read(file, type)) : Optional.empty();
        } catch (KronosException e) {
            return Optional.empty();
        }
    }

    private static List<String> names(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JSON))
                    .map(name -> name.substring(0, name.length() - JSON.length())).sorted().toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + directory, e);
        }
    }

    private record Loaded(FileTime modified, long size, ParticipantSnapshot snapshot) {
    }
}
