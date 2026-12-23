package com.kronos.benchmark.core.model.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The generated copies go through the constructor of the record, so its rules hold for them too. */
class ChangedCopyTest {

    private static final Snapshot SNAPSHOT = new Snapshot(Instant.EPOCH, "revision-1", List.of());

    private final ResourceResult resource = new ResourceResult("cloud-run-1", ResourceType.CLOUD_RUN, "project-1",
            "service", "europe-west1", List.of(), MissingReason.NO_PERMISSION, List.of());

    @Test
    @DisplayName("a changed copy keeps every other value and leaves the original as it was")
    void otherValues() {
        ResourceResult copy = resource.withSnapshots(List.of(SNAPSHOT)).withConfigurationProblem(null);

        assertThat(copy).isEqualTo(new ResourceResult("cloud-run-1", ResourceType.CLOUD_RUN, "project-1", "service",
                "europe-west1", List.of(SNAPSHOT), null, List.of()));
        assertThat(resource.snapshots()).isEmpty();
        assertThat(resource.configurationProblem()).isEqualTo(MissingReason.NO_PERMISSION);
    }

    @Test
    @DisplayName("a list that is changed later does not change the copy, and the copy's list cannot be changed")
    void immutable() {
        List<Snapshot> snapshots = new ArrayList<>(List.of(SNAPSHOT));
        ResourceResult copy = resource.withSnapshots(snapshots);
        snapshots.clear();

        assertThat(copy.snapshots()).containsExactly(SNAPSHOT);
        assertThatThrownBy(() -> copy.snapshots().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
