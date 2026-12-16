package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.RunSpecs;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.run.BenchmarkRunner;
import com.kronos.benchmark.worker.run.Cancellation;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

@Command(name = "run", mixinStandardHelpOptions = true, description = "Runs a benchmark and writes result.json.")
final class RunCommand implements Callable<Integer> {

    @Mixin
    private ConnectionOptions connection;

    @Option(names = "--config", required = true, paramLabel = "FILE", description = "Participant configuration")
    private Path config;

    @Option(names = "--preset", defaultValue = "trial",
            description = "trial: small local check. race: 1,000 users for 80 spaces. sustained: 1,500 operations/s for "
                    + "180 s, twice. full: race and sustained. Default: ${DEFAULT-VALUE}")
    private Preset preset;

    @Option(names = "--users", description = "Only for trial. Default: 50")
    private Integer users;

    @Option(names = "--rate", description = "Only for trial: operations per second. Default: 20")
    private Integer rate;

    @Option(names = "--duration", description = "Only for trial: measured seconds. Default: 15")
    private Integer duration;

    @Option(names = "--pre-allocated-vus", description = "Only for trial: virtual users at the start")
    private Integer preAllocated;

    @Option(names = "--max-vus",
            description = "Largest number of virtual users. Capacity of the load generator, not a limit for the "
                    + "application. Default: 2 x rate for trial, 4000 for sustained")
    private Integer maximum;

    @Option(names = "--opening-balance",
            description = "Money of every test user, in whole units of the currency. Default: 100")
    private BigDecimal openingBalance;

    @Option(names = "--random-seed", description = "Repeats the choices of an earlier run. Default: random")
    private Long randomSeed;

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        RunOptions options = new RunOptions(users, rate, duration, preAllocated, maximum, openingBalance);
        checked(() -> {
            options.check(preset);
            return options;
        });
        Instant now = Instant.now();
        ConfigurationReader.Loaded loaded = ConnectionOptions.read(config);
        loaded.warnings().forEach(issue -> out.println(Output.describe(issue)));
        ManagementKey key = connection.key();
        RunSpec request = checked(() -> RunSpecs.create(
                new RunRequest("1", RunIds.create(now), now, preset, options, loaded.document()),
                loaded.configuration().money(),
                randomSeed == null ? new SecureRandom().nextInt(Integer.MAX_VALUE) : randomSeed));

        Cancellation cancellation = new Cancellation();
        try (ShutdownGuard guard = ShutdownGuard.install(cancellation)) {
            RunResult result = new BenchmarkRunner(connection.environment(), key, cancellation)
                    .run(request, loaded.configuration());
            Output.print(result, out);
            out.println("Details: " + connection.environment().data().result(result.runId()));
            out.flush();
            return guard.exitWith(ExitCode.of(result.verdict()));
        }
    }

    /** Shows wrong options together with the usage of the command. */
    private <T> T checked(Supplier<T> choice) {
        try {
            return choice.get();
        } catch (InvalidOptionsException e) {
            throw new CommandLine.ParameterException(spec.commandLine(), e.getMessage());
        }
    }
}
