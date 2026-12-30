package com.kronos.benchmark.portal.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStage;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.portal.dto.application.ApplicationAccess;
import com.kronos.benchmark.portal.dto.application.ApplicationSummary;
import com.kronos.benchmark.portal.dto.application.ApplicationTarget;
import com.kronos.benchmark.portal.dto.application.TargetStatus;
import com.kronos.benchmark.portal.model.application.ApplicationOwner;
import com.kronos.benchmark.portal.model.application.ApplicationRole;
import com.kronos.benchmark.portal.model.application.TargetApproval;
import com.kronos.benchmark.portal.model.run.RunOwnership;
import com.kronos.benchmark.portal.model.run.RunRecord;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class ApplicationMapperTest {

    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");

    private final ApplicationMapper mapper = Mappers.getMapper(ApplicationMapper.class);

    @Test
    @DisplayName("sharing and access list the grants, the role of everyone and the excluded people of the owner's file")
    void sharing() {
        ApplicationOwner owner = new ApplicationOwner("owner@example.org", NOW)
                .granted("runner@example.org", ApplicationRole.RUNNER, NOW, "owner@example.org")
                .sharedWithEveryone(ApplicationRole.VIEWER, NOW, "owner@example.org")
                .revoked("out@example.org", NOW, "owner@example.org");

        assertThat(owner.excluded()).hasSize(1);
        assertThat(mapper.toSharing(owner))
                .isEqualTo(new ApplicationSummary.Sharing(owner.grants(), owner.everyone(), owner.excluded()));
        assertThat(mapper.toAccess(owner, List.of("new@example.org"))).isEqualTo(new ApplicationAccess(
                owner.grants(), owner.everyone(), owner.excluded(), List.of("new@example.org")));
    }

    @Test
    @DisplayName("an approved target names who approved it, but not whose approval it is")
    void target() {
        assertThat(mapper.toApprovedTarget(
                new TargetApproval("owner@example.org", "https://parking.example.org", "admin@example.org", NOW)))
                .isEqualTo(new ApplicationTarget("https://parking.example.org",
                        TargetStatus.APPROVED, "admin@example.org", NOW));
    }

    @Test
    @DisplayName("the last run shows the verdict of its status")
    void lastRun() {
        RunStatus status = new RunStatus("1", "run-1", RunState.FINISHED, RunStage.PUBLISH, null, 1, 1, NOW,
                Verdict.PASS, null);
        RunRecord run = new RunRecord("run-1", "app", "App", Preset.TRIAL, NOW, false, status, null, null, null, null,
                RunOwnership.NONE);

        assertThat(mapper.toLastRun(run, true))
                .isEqualTo(new ApplicationSummary.LastRun("run-1", Preset.TRIAL, NOW, Verdict.PASS, true));
    }
}
