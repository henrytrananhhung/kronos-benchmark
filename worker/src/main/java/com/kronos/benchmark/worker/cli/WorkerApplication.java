package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.validator.InvalidConfigurationException;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import java.io.PrintWriter;
import java.util.Map;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import picocli.CommandLine;
import picocli.CommandLine.Command;

/** Entry point of the benchmark worker. */
@Command(
        name = "worker",
        mixinStandardHelpOptions = true,
        version = "Kronos Benchmark worker 0.1.0",
        description = "Benchmarks a parking reservation application over HTTP.",
        footer = {"", "Exit codes: 0 PASS, 1 FAIL, 2 wrong usage or configuration, 3 INVALID, 4 INCOMPLETE,",
            "5 refused or internal error"},
        subcommands = {ValidateCommand.class, RunCommand.class, CleanupCommand.class, RecoverCommand.class,
            WatchCommand.class, MonitorCommand.class, LauncherCommand.class})
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class WorkerApplication implements Runnable {

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    public static void main(String[] args) {
        System.exit(commandLine(System.getenv()).execute(args));
    }

    static CommandLine commandLine(Map<String, String> variables) {
        CommandLine.IFactory standard = CommandLine.defaultFactory();
        CommandLine.IFactory factory = new CommandLine.IFactory() {
            @Override
            public <T> T create(Class<T> type) throws Exception {
                // The mixin is the only object that needs the environment.
                return type == ConnectionOptions.class
                        ? type.cast(new ConnectionOptions(WorkerEnvironment.from(variables), variables))
                        : standard.create(type);
            }
        };
        return new CommandLine(new WorkerApplication(), factory)
                .setCaseInsensitiveEnumValuesAllowed(true)
                .setExecutionExceptionHandler(WorkerApplication::explain);
    }

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    /** Expected problems get one clear sentence instead of a stack trace. */
    private static int explain(Exception exception, CommandLine command, CommandLine.ParseResult result)
            throws Exception {
        PrintWriter err = command.getErr();
        if (exception instanceof InvalidConfigurationException invalid) {
            err.println("The configuration cannot be used:");
            invalid.issues().forEach(issue -> err.println("  " + Output.describe(issue)));
            return ExitCode.USAGE;
        }
        if (exception instanceof KronosException) {
            err.println(exception.getMessage());
            return ExitCode.REFUSED;
        }
        err.println("Internal error: " + exception.getClass().getName());
        return ExitCode.REFUSED;
    }
}
