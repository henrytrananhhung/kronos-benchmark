package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.mapper.LoadedConfiguration;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import picocli.CommandLine.Option;

/** Options and settings that several commands share. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class ConnectionOptions {

    @Getter(AccessLevel.PACKAGE)
    private final WorkerEnvironment environment;
    private final Map<String, String> variables;

    @Option(names = "--key-file", paramLabel = "FILE",
            description = "File with the management key. Default: the key from the environment. Not read when the "
                    + "configuration has \"managementAuth\": {\"type\": \"NONE\"}. "
                    + "A key on the command line would be visible to others, so there is no such option.")
    private Path keyFile;

    /** Reads the key only when a configuration needs one. */
    KeySource keys() {
        return application -> ManagementKey.load(keyFile, variables);
    }

    static LoadedConfiguration read(Path file) {
        try {
            return new ConfigurationReader().read(Files.readString(file));
        } catch (IOException e) {
            throw new KronosException("The configuration " + file + " cannot be read");
        }
    }
}
