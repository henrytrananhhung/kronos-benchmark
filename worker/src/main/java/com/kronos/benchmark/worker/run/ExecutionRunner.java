package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.RunStatus.Stage;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.load.K6Runner;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.lock.LoadLock;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.BoardState;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.plan.OperationPlanner;
import com.kronos.benchmark.worker.plan.PlanWriter;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.Preparation;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.RunDirectory;
import com.kronos.benchmark.worker.state.StateStore;
import com.kronos.benchmark.worker.verify.Evidence;
import com.kronos.benchmark.worker.verify.EvidenceBuilder;
import com.kronos.benchmark.worker.verify.Verifier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs one workload from seed to cleanup. Cleanup always happens, whatever went wrong before. */
final class ExecutionRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ExecutionRunner.class);
    /** Time for seeding, preparing and starting k6. */
    private static final Duration PREPARATION = Duration.ofMinutes(5);
    /** A board may come from a cache that needs a moment. */
    private static final int BOARD_ATTEMPTS = 5;

    private final RunSpec spec;
    private final Participant participant;
    private final StateStore state;
    private final RunDirectory files;
    private final Path runtimeDirectory;
    private final K6Runner k6;
    private final LoadLock loadLock;
    private final Cancellation cancellation;

    ExecutionRunner(RunSpec spec, Participant participant, StateStore state, RunDirectory files,
            Path runtimeDirectory, K6Runner k6, LoadLock loadLock, Cancellation cancellation) {
        this.spec = spec;
        this.participant = participant;
        this.state = state;
        this.files = files;
        this.runtimeDirectory = runtimeDirectory;
        this.k6 = k6;
        this.loadLock = loadLock;
        this.cancellation = cancellation;
    }

    /** Longest time one workload may take. */
    static Duration longest(RunSpec spec, Workload workload) {
        return PREPARATION.plus(loadTime(spec, workload))
                .plusSeconds(spec.limits().settlementTimeoutSeconds()).plusMinutes(2);
    }

    private static Duration loadTime(RunSpec spec, Workload workload) {
        int seconds = workload.warmUpSeconds() + (workload.isRace() ? 0 : workload.durationSeconds());
        return Duration.ofSeconds(seconds).plusMillis(2L * spec.limits().requestTimeoutMillis()).plusMinutes(2);
    }

    /** What has been reached so far. Parts stay null when a step fails. */
    private static final class Progress {
        private Preparation preparation;
        private LoadResult load;
        private Verifier.Findings findings;
        private final List<String> notes = new ArrayList<>();
    }

    /**
     * @param last whether this is the last execution of the run. Its test data is kept for investigation until a person
     *             asks for the cleanup, unless the run was cancelled. Every other execution is always cleaned up, because
     *             the next one needs free spaces
     */
    ExecutionResult run(Workload workload, Consumer<Stage> stage, boolean last) {
        String batchId = spec.batchId(workload);
        Path runtime = runtimeDirectory.resolve(batchId);
        Progress progress = new Progress();
        state.open(new OpenBatch(batchId, spec.runId(), participant.configuration().application().id(), workload,
                Instant.now(), spec.configuration()));
        CleanupResult cleanup;
        try {
            execute(workload, batchId, runtime, progress, stage);
        } catch (KronosException e) {
            LOG.error("{}: {}", workload.id(), e.getMessage());
            progress.notes.add(e.getMessage());
        } catch (RuntimeException e) {
            // Messages of other libraries may quote login data, so only the kind and place are logged.
            LOG.error("{}: internal error {} at {}", workload.id(), e.getClass().getName(),
                    Arrays.stream(e.getStackTrace()).limit(8).toList());
            progress.notes.add("Internal error in Kronos: " + e.getClass().getSimpleName());
        } finally {
            deleteLoginData(runtime);
        }
        boolean keep = last && !cancellation.isRequested();
        if (keep) {
            state.retain(batchId);
            cleanup = CleanupResult.kept();
        } else {
            stage.accept(Stage.CLEANUP);
            cleanup = cleanUp(batchId);
        }
        ExecutionResult result = ExecutionResults.withCleanup(beforeCleanup(workload, batchId, progress), cleanup);
        // Saved before the marker is removed. Afterwards, nothing else would remember this execution.
        files.writeExecution(result);
        if (cleanup.confirmed()) {
            state.close(batchId);
        }
        return result;
    }

    private void execute(Workload workload, String batchId, Path runtime, Progress progress, Consumer<Stage> stage) {
        stage.accept(Stage.SEED);
        Instant loginUntil = Instant.ofEpochSecond(Instant.now().plus(longest(spec, workload)).getEpochSecond());
        SeededBatch batch = new Seeder(participant.management(), cancellation)
                .seed(spec, workload, loginUntil);
        VariableContext context = new VariableContext(
                spec.runId(), batchId, batch.booking(), participant.configuration().money());
        requireFreeBoard(participant.board().read(context, batch.users().getFirst()), batch);

        stage.accept(Stage.PREPARE);
        long start = System.nanoTime();
        List<PlannedOperation> plan =
                new OperationPlanner(batchId, workload, ParkingBenchmark.OPERATIONS, batch.booking().priceMinor(),
                        spec.randomSeed()).plan();
        long bytes = new PlanWriter(participant.configuration(), ParkingBenchmark.OPERATIONS,
                participant.targets().blockedRanges(), runtime)
                .write(spec, workload, batch, plan);
        progress.preparation = new Preparation(
                plan.size(), bytes, Duration.ofNanos(System.nanoTime() - start).toMillis());
        LOG.info("{}: prepared {} operations in {} ms", workload.id(), plan.size(),
                progress.preparation.durationMillis());

        cancellation.check();
        stage.accept(Stage.EXECUTE);
        progress.load = k6.run(workload, runtime, files.execution(workload.id()), loadTime(spec, workload));
        deleteLoginData(runtime);
        cancellation.check();

        stage.accept(Stage.AUDIT);
        Evidence evidence = collectEvidence(workload, batchId, batch, context, plan, progress.load);

        stage.accept(Stage.VERIFY);
        progress.findings =
                Verifier.verify(evidence, EvidenceBuilder.invalidIndexes(plan, progress.load));
        progress.notes.addAll(progress.findings.notes());
        JsonFiles.write(files.execution(workload.id()).resolve("verification.json"), progress.findings.checks());
        // The cleanup takes time. If the worker dies during it, a proven violation must not be lost.
        files.writeExecution(beforeCleanup(workload, batchId, progress));
    }

    private static void requireFreeBoard(BoardState board, SeededBatch batch) {
        long missing = batch.spaces().stream().filter(space -> !board.all().contains(space.key())).count();
        if (missing > 0) {
            throw new ParticipantException("The parking board does not show " + missing + " of the seeded spaces");
        }
        if (!board.reserved().isEmpty()) {
            throw new ParticipantException(
                    board.reserved().size() + " spaces are already reserved before the test on the parking board");
        }
    }

    private Evidence collectEvidence(Workload workload, String batchId, SeededBatch batch, VariableContext context,
            List<PlannedOperation> plan, LoadResult load) {
        AuditFacts audit = null;
        String auditProblem = null;
        try {
            audit = new AuditCollector(participant.management(), cancellation).collect(
                    spec.runId(), batchId, Duration.ofSeconds(spec.limits().settlementTimeoutSeconds()));
            JsonFiles.write(files.execution(workload.id()).resolve("audit.json"), audit);
        } catch (ParticipantException e) {
            auditProblem = e.getMessage();
        }
        BoardState board = null;
        String boardProblem = null;
        try {
            board = readBoard(context, batch, audit);
        } catch (ParticipantException e) {
            boardProblem = e.getMessage();
        }
        return new Evidence(workload, spec.limits(), batch, load,
                new EvidenceBuilder(participant.configuration(), workload, batch).attempts(plan, load, audit),
                audit, auditProblem, board, boardProblem);
    }

    /** Reads the board, and again while it still differs from the audit. */
    private BoardState readBoard(VariableContext context, SeededBatch batch, AuditFacts audit) {
        BoardState board = participant.board().read(context, batch.users().getFirst());
        for (int i = 1; i < BOARD_ATTEMPTS && audit != null && board.reserved().size() != reserved(audit); i++) {
            cancellation.pause(Duration.ofSeconds(1));
            board = participant.board().read(context, batch.users().getFirst());
        }
        return board;
    }

    private static long reserved(AuditFacts audit) {
        return audit.reservations().stream().map(item -> item.spaceId()).distinct().count();
    }

    private CleanupResult cleanUp(String batchId) {
        if (!loadLock.isFree()) {
            return new CleanupResult(false, "k6 is still alive, so the cleanup has to wait");
        }
        CleanupResult result = new BatchCleaner(participant.management()).clean(spec.runId(), batchId);
        if (!result.confirmed()) {
            LOG.error("{} is not cleaned up: {}", batchId, result.detail());
        }
        return result;
    }

    private static ExecutionResult beforeCleanup(Workload workload, String batchId, Progress progress) {
        return ExecutionResults.beforeCleanup(workload, batchId, progress.findings, progress.preparation,
                progress.load == null ? null : progress.load.usage(),
                progress.load == null ? null : progress.load.timing(), progress.notes);
    }

    private static void deleteLoginData(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            LOG.warn("Login data could not be deleted. It disappears when the container ends");
        }
    }
}
