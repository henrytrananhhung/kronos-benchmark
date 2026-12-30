package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.worker.run.Maintenance;
import com.kronos.benchmark.worker.run.Recovered;
import java.io.PrintWriter;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;
import picocli.CommandLine;

@Command(name = "recover", mixinStandardHelpOptions = true,
        description = "Cleans up after a worker that ended unexpectedly, and removes the test data that runs kept "
                + "(decision 100). Refused while any worker or k6 is alive.")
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
        Recovered recovered = new Maintenance(connection.environment(), connection.keys()).recover(application);
        PrintWriter out = spec.commandLine().getOut();
        recovered.batches().forEach(batch -> out.println("Cleaned up: " + batch));
        recovered.runs().forEach(run -> out.println("Result completed: " + run));
        if (recovered.batches().isEmpty() && recovered.runs().isEmpty()) {
            out.println("Nothing to recover");
        }
        return ExitCode.OK;
    }
}
