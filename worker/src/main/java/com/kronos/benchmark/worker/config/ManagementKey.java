package com.kronos.benchmark.worker.config;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.core.validator.HeaderRules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The management key of one application. It comes from a file or the environment, never from the command line. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ManagementKey {

    private static final String FILE_VARIABLE = "KRONOS_MANAGEMENT_KEY_FILE";
    private static final String VALUE_VARIABLE = "KRONOS_MANAGEMENT_KEY";

    @Getter
    private final String value;

    /** @param file file chosen on the command line, or null */
    public static ManagementKey load(Path file, Map<String, String> variables) {
        String value;
        if (file != null) {
            value = read(file);
        } else if (variables.containsKey(FILE_VARIABLE)) {
            value = read(Path.of(variables.get(FILE_VARIABLE)));
        } else {
            value = variables.getOrDefault(VALUE_VARIABLE, "");
        }
        if (!HeaderRules.isValidValue(value)) {
            throw new KronosException("There is no usable management key. Set " + VALUE_VARIABLE
                    + " in .env, or name a file with --key-file. An application whose seed, audit and cleanup need no "
                    + "key says so with \"managementAuth\": {\"type\": \"NONE\"}");
        }
        return new ManagementKey(value);
    }

    /** The keys that were entered in the portal. */
    public static KeySource storedIn(Path secretsDirectory) {
        return application -> stored(secretsDirectory, application.id(), application.baseUrl())
                .orElseThrow(() -> new KronosException("There is no management key for " + application.id() + " at "
                        + application.baseUrl() + ". Enter it under My App, step Connection, or choose there that these "
                        + "endpoints need none"));
    }

    /** Finds the key that was entered in the portal for this application at this address. */
    private static Optional<ManagementKey> stored(Path secretsDirectory, String applicationId, String baseUrl) {
        Path file = secretsDirectory.resolve(applicationId + ".json");
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        StoredKey stored = JsonFiles.read(file, StoredKey.class);
        return stored.isFor(baseUrl) && HeaderRules.isValidValue(stored.key())
                ? Optional.of(new ManagementKey(stored.key())) : Optional.empty();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file).strip();
        } catch (IOException e) {
            throw new KronosException("The management key file " + file + " cannot be read");
        }
    }

    @Override
    public String toString() {
        return "ManagementKey[hidden]";
    }
}
