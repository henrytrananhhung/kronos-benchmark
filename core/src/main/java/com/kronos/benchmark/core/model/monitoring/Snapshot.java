package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.With;

/**
 * The configuration of a resource as Google described it at one moment. It is what was set then, which need not be what
 * was set during the load.
 *
 * @param revision    the revision of a Cloud Run service, or null. A private name
 * @param readAgainAt later moments at which the monitor read exactly the same configuration again, in order. Kept as
 *                    moments instead of copies, so that a run with several executions proves a reading between each
 *                    two of them without repeating the settings (decision 108). Empty in files from before
 */
public record Snapshot(
        Instant capturedAt, String revision, List<Setting> settings,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) @With(AccessLevel.PRIVATE) List<Instant> readAgainAt) {

    public Snapshot {
        settings = List.copyOf(settings);
        readAgainAt = readAgainAt == null ? List.of() : List.copyOf(readAgainAt);
    }

    public Snapshot(Instant capturedAt, String revision, List<Setting> settings) {
        this(capturedAt, revision, settings, List.of());
    }

    /** Every moment at which this configuration was read. */
    public Stream<Instant> readings() {
        return Stream.concat(Stream.of(capturedAt), readAgainAt.stream());
    }

    /** Whether both say the same about the resource, whenever they were read. */
    public boolean isSameAs(Snapshot other) {
        return settings.equals(other.settings) && Objects.equals(revision, other.revision);
    }

    /** The same configuration, read once more. */
    public Snapshot readAgain(Instant at) {
        List<Instant> moments = new ArrayList<>(readAgainAt);
        moments.add(at);
        return withReadAgainAt(moments);
    }
}
