package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.worker.monitoring.GoogleAddresses;
import com.kronos.benchmark.worker.monitoring.Monitor;
import com.kronos.benchmark.worker.monitoring.ParticipantAccess;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine.Command;

/** Runs in its own container, which has neither the runs nor the keys. So it takes none of the usual options. */
@Command(name = "monitor", mixinStandardHelpOptions = true,
        description = "Collects measurements of Google Cloud for finished runs, and lists and changes the participants"
                + " of Kronos in the IAP policy of the portal. Only for a deployment on Google Cloud.")
final class MonitorCommand implements Callable<Integer> {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorCommand.class);

    @Override
    public Integer call() {
        Map<String, String> variables = System.getenv();
        DataLayout data = new DataLayout(Path.of(variables.getOrDefault("KRONOS_DATA_DIR", "/data")));
        GoogleAddresses addresses = GoogleAddresses.from(variables);
        participantAccess(variables).ifPresentOrElse(settings -> {
            // Its own thread: the measurements never wait for IAP, and a failure there never stops them.
            Thread thread = new Thread(() -> ParticipantAccess.create(data, addresses, settings).watch(),
                    "participant-access");
            thread.setDaemon(true);
            thread.start();
        }, () -> LOG.info("Participant access is not configured; only measurements are collected"));
        new Monitor(data, addresses).watch();
        return ExitCode.OK;
    }

    private static Optional<ParticipantAccess.Settings> participantAccess(Map<String, String> variables) {
        try {
            return ParticipantAccess.Settings.from(variables);
        } catch (KronosException e) {
            LOG.error("Participant access is off: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
