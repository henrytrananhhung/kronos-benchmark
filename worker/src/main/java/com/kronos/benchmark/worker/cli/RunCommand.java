package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.money.MoneyConverter;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.Preset;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.Workload;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.run.BenchmarkRunner;
import com.kronos.benchmark.worker.run.Cancellation;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

@Command(name = "run", mixinStandardHelpOptions = true, description = "Runs a benchmark and writes result.json.")
final class RunCommand implements Callable<Integer> {

    private static final DateTimeFormatter RUN_ID =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
    private static final int OFFICIAL_VIRTUAL_USERS = 4_000;
    private static final int DEFAULT_OPENING_BALANCE = 100;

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
                    + "application. Default: 2 x rate for trial, " + OFFICIAL_VIRTUAL_USERS + " for sustained")
    private Integer maximum;

    @Option(names = "--opening-balance",
            description = "Money of every test user, in whole units of the currency. Default: "
                    + DEFAULT_OPENING_BALANCE)
    private BigDecimal openingBalance;

    @Option(names = "--random-seed", description = "Repeats the choices of an earlier run. Default: random")
    private Long randomSeed;

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        List<Workload> workloads = workloads();
        ConfigurationReader.Loaded loaded = ConnectionOptions.read(config);
        loaded.warnings().forEach(issue -> out.println(Output.describe(issue)));
        ManagementKey key = connection.key();
        SecureRandom random = new SecureRandom();
        Instant now = Instant.now();
        RunSpec request = new RunSpec("1", runId(now, random), now, preset,
                randomSeed == null ? random.nextInt(Integer.MAX_VALUE) : randomSeed,
                openingBalanceMinor(loaded.configuration().money()), Limits.PROPOSED, workloads, loaded.document());

        Cancellation cancellation = new Cancellation();
        try (ShutdownGuard guard = ShutdownGuard.install(cancellation)) {
            RunResult result = new BenchmarkRunner(connection.environment(), key, cancellation)
                    .run(request, loaded.configuration());
            Output.print(result, out);
            out.println("Details: " + connection.environment().runsDirectory()
                    .resolve(result.runId()).resolve("result.json"));
            out.flush();
            return guard.exitWith(ExitCode.of(result.verdict()));
        }
    }

    private List<Workload> workloads() {
        boolean trialOnly = Stream.of(users, rate, duration, preAllocated).anyMatch(option -> option != null);
        if (preset != Preset.TRIAL && trialOnly) {
            throw usage("--users, --rate, --duration and --pre-allocated-vus are only for the trial preset. "
                    + "The official presets are fixed");
        }
        if (preset == Preset.RACE && maximum != null) {
            throw usage("--max-vus has no meaning for a race. Every user has exactly one virtual user");
        }
        int official = positive("--max-vus", maximum, OFFICIAL_VIRTUAL_USERS);
        return switch (preset) {
            case TRIAL -> List.of(trial());
            case RACE -> List.of(Workload.race());
            case SUSTAINED -> sustained(official);
            case FULL -> Stream.concat(Stream.of(Workload.race()), sustained(official).stream()).toList();
        };
    }

    private static List<Workload> sustained(int virtualUsers) {
        return List.of(Workload.sustained("sustained-1", virtualUsers), Workload.sustained("sustained-2", virtualUsers));
    }

    private Workload trial() {
        int perSecond = positive("--rate", rate, 20);
        int largest = positive("--max-vus", maximum, 2 * perSecond);
        int start = positive("--pre-allocated-vus", preAllocated, Math.min(largest, Math.max(10, perSecond)));
        if (start > largest) {
            throw usage("--pre-allocated-vus must not be larger than --max-vus");
        }
        return Workload.trial(positive("--users", users, 50), perSecond, positive("--duration", duration, 15), start,
                largest);
    }

    private int positive(String name, Integer value, int defaultValue) {
        if (value != null && value < 1) {
            throw usage(name + " must be at least 1");
        }
        return value == null ? defaultValue : value;
    }

    private long openingBalanceMinor(MoneySettings money) {
        BigDecimal amount = openingBalance == null ? BigDecimal.valueOf(DEFAULT_OPENING_BALANCE) : openingBalance;
        if (amount.signum() <= 0) {
            throw usage("--opening-balance must be positive");
        }
        return new MoneyConverter(new MoneySettings(money.currency(), money.decimals(), MoneySettings.Unit.MAJOR))
                .toMinor(amount);
    }

    private static String runId(Instant now, SecureRandom random) {
        byte[] suffix = new byte[3];
        random.nextBytes(suffix);
        return RUN_ID.format(now) + "-" + HexFormat.of().formatHex(suffix);
    }

    private CommandLine.ParameterException usage(String message) {
        return new CommandLine.ParameterException(spec.commandLine(), message);
    }
}
