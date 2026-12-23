package com.kronos.benchmark.worker.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs a small program with the worker's log settings in a process of its own, because the log ends with the JVM. */
class WorkerLogTest {

    private static final String LINE = "\\d\\d:\\d\\d:\\d\\d\\.\\d{3} ";

    @TempDir
    private Path directory;

    @Test
    @DisplayName("the log goes to stderr until the shutdown has ended, and stdout holds only results")
    void streams() throws IOException, InterruptedException {
        Path out = directory.resolve("out.txt");
        Path err = directory.resolve("err.txt");
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), Program.class.getName())
                .redirectOutput(out.toFile()).redirectError(err.toFile()).start();

        assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();

        assertThat(Files.readAllLines(out)).containsExactly("RESULT");
        List<String> log = Files.readAllLines(err);
        assertThat(log.get(0)).matches(LINE + "INFO  WorkerLogTest\\$Program - 5 of \\{} operations");
        assertThat(log.get(1)).matches(LINE + "ERROR WorkerLogTest\\$Program - internal error");
        assertThat(log.get(2)).isEqualTo("java.lang.IllegalStateException: outside");
        assertThat(log.get(3)).startsWith("\tat " + Program.class.getName() + ".main(");
        assertThat(log).contains("Caused by: java.lang.IllegalArgumentException: inside");
        assertThat(log.getLast()).matches(LINE + "WARN  WorkerLogTest\\$Program - the cleanup has ended");
        assertThat(log).noneMatch(line -> line.contains("DEBUG") || line.contains("SLF4J") || line.contains("StatusLogger"));
    }

    static final class Program {

        private static final Logger LOG = LoggerFactory.getLogger(Program.class);

        private Program() {
        }

        public static void main(String[] arguments) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    // Other shutdown hooks run at the same time and have ended by then.
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                LOG.warn("the cleanup has ended");
            }));
            LOG.debug("not shown");
            LOG.info("{} of {} operations", 5, "{}");
            LOG.error("internal error", new IllegalStateException("outside", new IllegalArgumentException("inside")));
            System.out.println("RESULT");
        }
    }
}
