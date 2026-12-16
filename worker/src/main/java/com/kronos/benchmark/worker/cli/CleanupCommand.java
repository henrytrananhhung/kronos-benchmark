package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.worker.run.Maintenance;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine;

@Command(name = "cleanup", mixinStandardHelpOptions = true,
        description = "Removes the test data of one batch. Use it when Kronos has no marker of the batch; "
                + "otherwise use recover.")
final class CleanupCommand implements Callable<Integer> {

    @Mixin
    private ConnectionOptions connection;

    @Option(names = "--config", required = true, paramLabel = "FILE", description = "Participant configuration")
    private Path config;

    @Option(names = "--batch", required = true, paramLabel = "ID", description = "Batch ID, see result.json")
    private String batch;

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        if (!batch.matches("[a-z0-9][a-z0-9-]{5,62}")) {
            throw new CommandLine.ParameterException(spec.commandLine(), "This is not a batch ID");
        }
        new Maintenance(connection.environment(), connection.keys())
                .cleanUp(ConnectionOptions.read(config).configuration(), batch);
        spec.commandLine().getOut().println(batch + " is clean");
        return ExitCode.OK;
    }
}
