package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.validator.TargetPolicy;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

@Command(name = "validate", mixinStandardHelpOptions = true,
        description = "Checks a participant configuration and its address. Sends nothing.")
final class ValidateCommand implements Callable<Integer> {

    @Mixin
    private ConnectionOptions connection;

    @Option(names = "--config", required = true, paramLabel = "FILE", description = "Participant configuration")
    private Path config;

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        ConfigurationReader.Loaded loaded = ConnectionOptions.read(config);
        loaded.warnings().forEach(issue -> out.println(Output.describe(issue)));
        new TargetPolicy(connection.environment().allowPrivateTargets())
                .check(loaded.configuration().application().baseUrl());
        out.println("The configuration of " + loaded.configuration().application().name() + " is valid");
        return ExitCode.OK;
    }
}
