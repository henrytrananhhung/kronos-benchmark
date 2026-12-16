package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.worker.run.Maintenance;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

@Command(name = "recover", mixinStandardHelpOptions = true,
        description = "Cleans up after a worker that ended unexpectedly. Refused while any worker or k6 is alive.")
final class RecoverCommand implements Callable<Integer> {

    @Mixin
    private ConnectionOptions connection;

    @Option(names = "--application", paramLabel = "ID",
            description = "Which application to recover. Needed only when several have open batches, because the "
                    + "management key belongs to one of them.")
    private String application;

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        List<String> recovered =
                new Maintenance(connection.environment(), connection.key()).recover(application);
        spec.commandLine().getOut().println(
                recovered.isEmpty() ? "Nothing to recover" : "Recovered: " + String.join(", ", recovered));
        return ExitCode.OK;
    }
}
