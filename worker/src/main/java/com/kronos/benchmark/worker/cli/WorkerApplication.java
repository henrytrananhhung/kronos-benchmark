package com.kronos.benchmark.worker.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

/** Entry point of the benchmark worker. */
@Command(
        name = "worker",
        mixinStandardHelpOptions = true,
        version = "Kronos Benchmark worker 0.1.0",
        description = "Benchmarks a parking reservation application over HTTP.")
public final class WorkerApplication implements Runnable {

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    private WorkerApplication() {
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new WorkerApplication()).execute(args));
    }

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }
}
