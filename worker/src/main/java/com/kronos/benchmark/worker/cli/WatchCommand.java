package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.worker.model.Cancellation;
import com.kronos.benchmark.worker.watch.RequestWatcher;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

@Command(name = "watch", mixinStandardHelpOptions = true,
        description = "Waits for benchmark requests of the portal and runs them one after another.")
final class WatchCommand implements Callable<Integer> {

    @Mixin
    private ConnectionOptions connection;

    @Override
    public Integer call() {
        Cancellation stop = new Cancellation();
        try (ShutdownGuard guard = ShutdownGuard.install(stop)) {
            new RequestWatcher(connection.environment(), stop).watch();
            return guard.exitWith(ExitCode.OK);
        }
    }
}
