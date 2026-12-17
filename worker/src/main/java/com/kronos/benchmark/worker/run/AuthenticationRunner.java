package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation.Input;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.client.BusinessClient.Answer;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.Conformance;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.StateStore;
import com.kronos.benchmark.worker.verify.AuthenticationVerifier;
import com.kronos.benchmark.worker.verify.AuthenticationVerifier.Login;
import com.kronos.benchmark.worker.verify.AuthenticationVerifier.Probe;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends each business request once without a login, once with a changed one and once with a valid one. It runs after
 * the load, because an application may block a sender after refused logins, and with a batch of its own, so that no
 * measured number or check contains these requests.
 */
final class AuthenticationRunner {

    /** Name of the batch. No workload has it, so a recovery only cleans the batch up. */
    static final String ID = "authentication";
    /** Longest time of everything here, without the cleanup. */
    static final Duration LONGEST = Duration.ofMinutes(5);

    private static final Logger LOG = LoggerFactory.getLogger(AuthenticationRunner.class);
    /** A few requests need less time to settle than a load. */
    private static final Duration SETTLEMENT = Duration.ofSeconds(30);

    private final RunSpec spec;
    private final Participant participant;
    private final StateStore state;
    private final Cancellation cancellation;

    AuthenticationRunner(RunSpec spec, Participant participant, StateStore state, Cancellation cancellation) {
        this.spec = spec;
        this.participant = participant;
        this.state = state;
        this.cancellation = cancellation;
    }

    /** What has been reached so far. */
    private static final class Progress {
        private final List<Probe> probes = new ArrayList<>();
        private AuditFacts audit;
        private String problem;
    }

    /** The test data is removed in any case. What was not reached, also after a cancellation, is incomplete. */
    Conformance run() {
        List<Check> checks = new ArrayList<>();
        List<BenchmarkOperation> tested = new ArrayList<>();
        for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
            if (!participant.configuration().needsLogin()) {
                checks.add(AuthenticationVerifier.notApplicable(
                        type, "The configuration says that the business APIs need no login"));
            } else if (participant.configuration().operations().get(type).isPublic()) {
                checks.add(AuthenticationVerifier.notApplicable(
                        type, "The configuration says that this API is open on purpose"));
            } else {
                tested.add(type);
            }
        }
        if (tested.isEmpty()) {
            return Conformance.of(checks, null);
        }

        int users = tested.size() * Login.values().length;
        Workload batch = new Workload(ID, Workload.Type.RACE, users, ParkingBenchmark.SPACES, null, null, 0, null,
                users, users, null);
        String batchId = spec.batchId(batch);
        Progress progress = new Progress();
        state.open(new OpenBatch(batchId, spec.runId(), participant.configuration().application().id(), batch,
                Instant.now(), spec.configuration()));
        CleanupResult cleanup;
        try {
            send(tested, batch, batchId, progress);
        } catch (KronosException e) {
            progress.problem = e.getMessage();
        } catch (RuntimeException e) {
            // Messages of other libraries may quote login data.
            LOG.error("{}: internal error {}", ID, e.getClass().getName());
            progress.problem = "Internal error in Kronos: " + e.getClass().getSimpleName();
        } finally {
            cleanup = new BatchCleaner(participant.management()).clean(spec.runId(), batchId);
        }
        if (cleanup.confirmed()) {
            state.close(batchId);
        }
        for (BenchmarkOperation type : tested) {
            List<Probe> own = progress.probes.stream().filter(probe -> probe.operation().equals(type)).toList();
            checks.add(AuthenticationVerifier.refusal(type, own, progress.problem));
        }
        checks.add(AuthenticationVerifier.noTrace(progress.probes, progress.audit, progress.problem));
        return Conformance.of(checks, cleanup);
    }

    private void send(List<BenchmarkOperation> operations, Workload workload, String batchId, Progress progress) {
        Instant loginUntil = Instant.ofEpochSecond(Instant.now().plus(LONGEST).getEpochSecond());
        SeededBatch batch = new Seeder(participant.management(), cancellation).seed(spec, workload, loginUntil);
        int user = 0;
        for (BenchmarkOperation type : operations) {
            for (Login login : Login.values()) {
                cancellation.check();
                progress.probes.add(send(type, login, batch, batchId, user++));
            }
        }
        progress.audit = new AuditCollector(participant.management(), cancellation)
                .collect(spec.runId(), batchId, SETTLEMENT);
    }

    /** Every request has its own user and its own space, so a stored record names the request it came from. */
    private Probe send(BenchmarkOperation type, Login login, SeededBatch batch, String batchId, int number) {
        SeededUser user = batch.users().get(number);
        VariableContext context = new VariableContext(
                spec.runId(), batchId, batch.booking(), participant.configuration().money())
                .user(user).operation(UUID.randomUUID());
        if (type.uses(Input.SPACE)) {
            context.space(batch.spaces().get(number));
        }
        if (type.uses(Input.AMOUNT)) {
            context.deposit(batch.booking().priceMinor());
        }
        Answer answer = participant.business().send(type, context, switch (login) {
            case MISSING -> Map.of();
            case INVALID -> ChangedLogin.of(user.headers());
            case VALID -> user.headers();
        });
        if (answer.status() == 0) {
            // Waiting for the same silence again would only take time.
            throw new ParticipantException("The application did not answer a request for " + type.plural());
        }
        return new Probe(type, login, user.userId(), answer.status(), answer.outcome());
    }
}
