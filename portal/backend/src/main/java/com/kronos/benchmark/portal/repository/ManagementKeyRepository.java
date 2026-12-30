package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.config.PortalProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Management keys on their own protected volume. There is deliberately no method that returns a key. */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ManagementKeyRepository {

    private final PortalProperties properties;

    /**
     * Replaces the key of an application. It is valid only for this address. Entering the same key again changes
     * nothing, so that its time stays the time of the last real change.
     */
    public synchronized void save(String applicationId, String baseUrl, String key) {
        StoredKey stored = new StoredKey(baseUrl, key);
        Path file = file(applicationId);
        if (!Files.isRegularFile(file) || !JsonFiles.read(file, StoredKey.class).equals(stored)) {
            JsonFiles.writePrivate(file, stored);
        }
    }

    public boolean isSaved(String applicationId, String baseUrl) {
        Path file = file(applicationId);
        return Files.isRegularFile(file) && JsonFiles.read(file, StoredKey.class).isFor(baseUrl);
    }

    /** Whether any key is stored for the application, whatever its address. */
    public boolean exists(String applicationId) {
        return Files.isRegularFile(file(applicationId));
    }

    /** When the key for this address was changed for the last time, or empty when there is none. */
    public Optional<Instant> savedAt(String applicationId, String baseUrl) {
        if (!isSaved(applicationId, baseUrl)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.getLastModifiedTime(file(applicationId)).toInstant());
        } catch (IOException e) {
            throw new KronosException("Cannot read the key of " + applicationId, e);
        }
    }

    /** Removes the key, whatever address it was entered for. */
    public synchronized void delete(String applicationId) {
        try {
            Files.deleteIfExists(file(applicationId));
        } catch (IOException e) {
            throw new KronosException("Cannot delete the key of " + applicationId, e);
        }
    }

    private Path file(String applicationId) {
        return properties.secretsDirectory().resolve(applicationId + ".json");
    }
}
