package com.kronos.benchmark.portal.security;

import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.model.AuthMode;
import com.kronos.benchmark.portal.model.application.ApplicationOwner;
import com.kronos.benchmark.portal.model.application.ApplicationRole;
import com.kronos.benchmark.portal.model.run.RunRecord;
import com.kronos.benchmark.portal.model.run.Visibility;
import com.kronos.benchmark.portal.repository.ApplicationRepository;
import java.util.Objects;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The one place that decides what a person may do with an application and its runs (decision 106). Rights on a run come
 * from the person's role on the run's application today, so a grant covers all past and future runs, and an ended
 * access ends them all. The only exception: who started a run keeps following, stopping and cleaning up that run while it
 * is unfinished, also without a role.
 */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class RunAccess {

    private final ApplicationRepository applications;
    private final PortalProperties properties;

    /**
     * The role of this person on the application, empty for nobody. Sharing counts only in a shared deployment, where
     * people sign in; locally the one person administers everything.
     */
    public Optional<ApplicationRole> role(String applicationId, CurrentUser user) {
        if (user.admin()) {
            return Optional.of(ApplicationRole.ADMIN);
        }
        Optional<ApplicationOwner> owner = applicationId == null ? Optional.empty() : applications.owner(applicationId);
        Optional<ApplicationRole> role = owner.flatMap(found -> found.roleOf(user.email()));
        return properties.auth().mode() == AuthMode.IAP ? role : role.filter(ApplicationRole.OWNER::equals);
    }

    /**
     * What this person may do with a run.
     *
     * @param unfinished whether the run waits, runs, or still has test data in the application
     */
    public RunRights rights(RunRecord run, boolean unfinished, CurrentUser user) {
        if (user.admin()) {
            return RunRights.ADMIN;
        }
        Optional<ApplicationRole> role = roleOnRun(run, user);
        boolean report = role.isPresent();
        boolean manage = role.filter(found -> found.atLeast(ApplicationRole.OWNER)).isPresent();
        boolean starter = user.email().equals(run.ownership().startedBy());
        boolean finished = run.status() != null && run.status().state() == RunState.FINISHED;
        boolean sharedCopy = run.ownership().visibility() == Visibility.SHARED && finished;
        boolean control = manage || starter && unfinished;
        return new RunRights(report, sharedCopy, report || starter && unfinished, control, manage, false);
    }

    /** Whether this person may read the full report of the run, whatever its state. */
    public boolean readsReport(RunRecord run, CurrentUser user) {
        return user.admin() || roleOnRun(run, user).isPresent();
    }

    /**
     * The role on the application of the run. A run without a known owner belongs to the administrators. A run whose
     * application file names another owner counts only for the owner of the run.
     */
    private Optional<ApplicationRole> roleOnRun(RunRecord run, CurrentUser user) {
        String owner = run.ownership().owner();
        if (owner == null) {
            return Optional.empty();
        }
        Optional<ApplicationOwner> file =
                run.applicationId() == null ? Optional.empty() : applications.owner(run.applicationId());
        if (file.isEmpty() || !Objects.equals(file.get().owner(), owner)) {
            return user.email().equals(owner) ? Optional.of(ApplicationRole.OWNER) : Optional.empty();
        }
        return role(run.applicationId(), user);
    }
}
