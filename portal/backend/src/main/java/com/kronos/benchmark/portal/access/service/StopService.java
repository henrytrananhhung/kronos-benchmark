package com.kronos.benchmark.portal.access.service;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.portal.access.model.StopAnswer;
import com.kronos.benchmark.portal.access.repository.StopRepository;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.common.exception.PortalException;
import com.kronos.benchmark.portal.common.model.AuditEntry;
import com.kronos.benchmark.portal.common.repository.AuditRepository;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Stops Kronos and its VM when an administrator asks for it (decision 112). The portal only asks. Whether anything is
 * unfinished is decided on the VM, which then stops in the same step.
 */
@Service
public class StopService {

    /** The VM answers within a second. */
    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final Duration PAUSE = Duration.ofMillis(200);

    private final AuthMode mode;
    private final StopRepository stops;
    private final AuditRepository audit;
    private final Clock clock;
    private final Duration patience;
    private final ReentrantLock asking = new ReentrantLock();

    @Autowired
    StopService(PortalProperties properties, StopRepository stops, AuditRepository audit, Clock clock) {
        this(properties.auth().mode(), stops, audit, clock, PATIENCE);
    }

    StopService(AuthMode mode, StopRepository stops, AuditRepository audit, Clock clock, Duration patience) {
        this.mode = mode;
        this.stops = stops;
        this.audit = audit;
        this.clock = clock;
        this.patience = patience;
    }

    /** The VM's last answer. A stop that has begun can still fail, and then this says why Kronos goes on. */
    public StopAnswer answer(CurrentUser user) {
        requireAdmin(user);
        return stops.answer().orElse(StopAnswer.NONE);
    }

    public StopAnswer stop(CurrentUser user) {
        requireAdmin(user);
        if (mode == AuthMode.LOCAL) {
            throw PortalException.conflict("NOT_AVAILABLE_LOCALLY",
                    "Only a shared deployment on Google Cloud can be stopped here");
        }
        if (!asking.tryLock()) {
            throw PortalException.conflict("STOP_IN_PROGRESS", "Another administrator is stopping Kronos right now");
        }
        try {
            record(user, "STOP_REQUESTED", null);
            StopAnswer answer = ask();
            if (!answer.stopping()) {
                record(user, "STOP_REFUSED", String.join(" ", answer.reasons()));
            }
            return answer;
        } finally {
            asking.unlock();
        }
    }

    /** A request that the VM has not taken in time is taken back, so that it cannot stop Kronos later. */
    private StopAnswer ask() {
        stops.ask();
        Optional<StopAnswer> answer = waitForAnswer();
        if (answer.isEmpty() && stops.takeBack()) {
            return StopAnswer.refused("The VM did not answer, so the request was taken back. platform.sh deactivate"
                    + " stops Kronos without this page.");
        }
        // Without an answer the VM has taken the request at the last moment.
        return answer.or(this::waitForAnswer).orElseGet(() -> StopAnswer.refused(
                "The VM has taken the request but does not answer. platform.sh status shows its state."));
    }

    private Optional<StopAnswer> waitForAnswer() {
        Instant end = clock.instant().plus(patience);
        Optional<StopAnswer> answer = stops.answer();
        while (answer.isEmpty() && clock.instant().isBefore(end)) {
            try {
                Thread.sleep(PAUSE);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new KronosException("Interrupted while waiting for the VM", e);
            }
            answer = stops.answer();
        }
        return answer;
    }

    private void record(CurrentUser user, String action, String detail) {
        audit.append(new AuditEntry(clock.instant(), user.email(), action, null, null, detail));
    }

    private static void requireAdmin(CurrentUser user) {
        if (!user.admin()) {
            throw PortalException.forbidden("Only an administrator of Kronos can do this");
        }
    }
}
