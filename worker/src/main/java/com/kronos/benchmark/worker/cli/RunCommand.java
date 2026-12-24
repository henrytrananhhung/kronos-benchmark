package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.worker.model.Cancellation;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.RunSpecs;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.run.BenchmarkRunner;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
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
            description = "trial: the fixed integration trial. race: official, 1,000 users for 80 spaces. sustained: "
                    + "official, 1,500 operations/s for 180 s. full: official race and sustained. custom: your own "
                    + "load, never official. Default: ${DEFAULT-VALUE}")
    private Preset preset;

    @Option(names = "--shape", description = "custom only: race or sustained")
    private Workload.Type shape;

    @Option(names = "--users", description = "custom only: test users. In a race, one reservation each. "
            + "Default: 1000 for a race, 50 otherwise")
    private Integer users;

    @Option(names = "--rate", description = "custom sustained only: operations per second. Default: 20")
    private Integer rate;

    @Option(names = "--duration", description = "custom sustained only: measured seconds. Default: 15")
    private Integer duration;

    @Option(names = "--executions",
            description = "sustained, full and custom sustained: executions one after the other. Default: 1")
    private Integer executions;

    @Option(names = "--mix", paramLabel = "R,S,D", converter = MixConverter.class,
            description = "sustained, full and custom sustained: percent of reservations, space reads and deposits, "
                    + "whole numbers with a total of 100. Official: at least 70%% reservations. Default: 70,20,10")
    private OperationMix mix;

    @Option(names = "--pre-allocated-vus",
            description = "sustained, full and custom sustained: virtual users at the start. Official: at least 1500. "
                    + "Default: 1500 official, the rate or at least 10 for custom")
    private Integer preAllocated;

    @Option(names = "--max-vus",
            description = "sustained, full and custom sustained: largest number of virtual users. Capacity of the load "
                    + "generator, not a limit for the application. Default: 4000 official, or the pre-allocated number if that is larger; 2 x rate for custom")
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
        RunOptions options =
                new RunOptions(users, rate, duration, preAllocated, maximum, openingBalance, shape, executions, mix);
        checked(() -> Workloads.of(preset, options));
        Instant now = Instant.now();
        ConfigurationReader.Loaded loaded = ConnectionOptions.read(config);
        loaded.warnings().forEach(issue -> out.println(Output.describe(issue)));
        RunSpec request = checked(() -> RunSpecs.create(
                new RunRequest("1", RunIds.create(now), now, preset, options, loaded.document()),
                loaded.configuration().money(),
                randomSeed == null ? new SecureRandom().nextInt(Integer.MAX_VALUE) : randomSeed));

        Cancellation cancellation = new Cancellation();
        try (ShutdownGuard guard = ShutdownGuard.install(cancellation)) {
            RunResult result = new BenchmarkRunner(connection.environment(), connection.keys(), cancellation)
                    .run(request, loaded.configuration());
            Output.print(result, out);
            out.println("Details: " + connection.environment().data().result(result.runId()));
            out.flush();
            return guard.exitWith(ExitCode.of(result.verdict()));
        }
    }

    /** Reads "70,20,10". */
    static final class MixConverter implements CommandLine.ITypeConverter<OperationMix> {

        @Override
        public OperationMix convert(String value) {
            String[] parts = value.split(",", -1);
            if (parts.length != ParkingBenchmark.OPERATIONS.all().size()) {
                throw new CommandLine.TypeConversionException(
                        "Give three whole numbers for reservations, space reads and deposits, such as 70,20,10");
            }
            try {
                return OperationMix.of(ParkingBenchmark.OPERATIONS,
                        Arrays.stream(parts).mapToInt(part -> Integer.parseInt(part.strip())).toArray());
            } catch (NumberFormatException e) {
                throw new CommandLine.TypeConversionException("The shares must be whole numbers, such as 70,20,10");
            }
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
