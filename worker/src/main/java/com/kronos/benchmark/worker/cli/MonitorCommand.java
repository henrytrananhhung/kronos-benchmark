package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.worker.monitoring.GoogleAddresses;
import com.kronos.benchmark.worker.monitoring.Monitor;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;

/** Runs in its own container, which has neither the runs nor the keys. So it takes none of the usual options. */
@Command(name = "monitor", mixinStandardHelpOptions = true,
        description = "Collects measurements of Google Cloud for finished runs. Only for a deployment on Google Cloud.")
final class MonitorCommand implements Callable<Integer> {

    @Override
    public Integer call() {
        Map<String, String> variables = System.getenv();
        new Monitor(new DataLayout(Path.of(variables.getOrDefault("KRONOS_DATA_DIR", "/data"))),
                GoogleAddresses.from(variables)).watch();
        return ExitCode.OK;
    }
}
