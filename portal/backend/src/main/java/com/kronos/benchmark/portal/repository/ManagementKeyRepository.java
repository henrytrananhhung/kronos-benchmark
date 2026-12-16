package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.config.PortalProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Repository;

/** Management keys on their own protected volume. There is deliberately no method that returns a key. */
@Repository
public class ManagementKeyRepository {

    private final Path directory;

    ManagementKeyRepository(PortalProperties properties) {
        this.directory = properties.secretsDirectory();
    }

    /** Replaces the key of an application. It is valid only for this address. */
    public void save(String applicationId, String baseUrl, String key) {
        JsonFiles.writePrivate(file(applicationId), new StoredKey(baseUrl, key));
    }

    public boolean isSaved(String applicationId, String baseUrl) {
        Path file = file(applicationId);
        return Files.isRegularFile(file) && JsonFiles.read(file, StoredKey.class).isFor(baseUrl);
    }

    private Path file(String applicationId) {
        return directory.resolve(applicationId + ".json");
    }
}
