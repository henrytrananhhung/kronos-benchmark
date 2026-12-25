package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.worker.launcher.Launcher;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import picocli.CommandLine.Command;

/** Runs on Cloud Run, without the folders and keys of the other commands. So it takes none of the usual options. */
@Command(name = "launcher", mixinStandardHelpOptions = true,
        description = "Serves the page that shows whether Kronos is on and starts its machine. Only for a deployment on"
                + " Google Cloud, behind Identity-Aware Proxy.")
final class LauncherCommand implements Callable<Integer> {

    @Override
    public Integer call() throws InterruptedException {
        Launcher.start(System.getenv());
        // Until Cloud Run ends the container.
        new CountDownLatch(1).await();
        return ExitCode.OK;
    }
}
