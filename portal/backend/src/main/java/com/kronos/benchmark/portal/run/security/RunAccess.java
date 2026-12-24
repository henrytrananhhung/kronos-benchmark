package com.kronos.benchmark.portal.run.security;

import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.portal.application.model.ApplicationOwner;
import com.kronos.benchmark.portal.application.model.ApplicationRole;
import com.kronos.benchmark.portal.application.repository.ApplicationRepository;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.kronos.benchmark.portal.run.model.RunRecord;
import com.kronos.benchmark.portal.run.model.Visibility;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * The one place that decides what a person may do with an application and its runs (decision 106). Rights on a run come
 * from the person's role on the run's application today, so a grant covers all past and future runs, and an ended
 * access ends them all. The only exception: who started a run keeps following, stopping and cleaning up that run while it
 * is unfinished, also without a role.
 */
@Service
public class RunAccess {

    private final ApplicationRepository applications;
    private final boolean shared;

    RunAccess(ApplicationRepository applications, PortalProperties properties) {
        this.applications = applications;
        this.shared = properties.auth().mode() == AuthMode.IAP;
    }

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
        return shared ? role : role.filter(ApplicationRole.OWNER::equals);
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
        boolean finished = run.status() != null && run.status().state() == RunStatus.State.FINISHED;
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

    /**
     * @param report     the whole report and the infrastructure with resource names, of every run of the application
     * @param sharedCopy the reduced copy that the owner published for everybody, without names or setup
     * @param status     progress and state; also for who started an unfinished run and has no role any more
     * @param control    stop and clean up: the owner and administrators every run, everybody else only unfinished runs
     *                   that this person started
     * @param manage     owner-level: sharing of the report, evidence, collecting the measurements again
     * @param admin      only administrators: delete the report
     */
    public record RunRights(
            boolean report, boolean sharedCopy, boolean status, boolean control, boolean manage, boolean admin) {

        static final RunRights ADMIN = new RunRights(true, true, true, true, true, true);

        /** Whether the run exists for this person at all. */
        public boolean readable() {
            return report || status || sharedCopy;
        }
    }
}
