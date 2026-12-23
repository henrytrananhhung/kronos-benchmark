package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.model.ApplicationOwner;
import com.kronos.benchmark.portal.model.StoredApplication;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Saved configurations, one file for each application, exactly as they were written. */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ApplicationRepository {

    /** The same rule as in the configuration schema. IDs become file names, so nothing else may pass. */
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}");
    private static final String SUFFIX = ".json";

    private final DataLayout data;

    public List<StoredApplication> findAll() {
        if (!Files.isDirectory(data.applications())) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(data.applications())) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(SUFFIX))
                    .map(name -> name.substring(0, name.length() - SUFFIX.length()))
                    .sorted()
                    .map(this::find)
                    .flatMap(Optional::stream)
                    .toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + data.applications(), e);
        }
    }

    public Optional<StoredApplication> find(String id) {
        if (!ID.matcher(id).matches() || !Files.isRegularFile(data.application(id))) {
            return Optional.empty();
        }
        Path file = data.application(id);
        try {
            return Optional.of(
                    new StoredApplication(id, Files.readString(file), Files.getLastModifiedTime(file).toInstant(),
                            owner(id).map(ApplicationOwner::owner).orElse(null)));
        } catch (IOException e) {
            throw new KronosException("Cannot read " + file, e);
        }
    }

    /** Who created the application with this ID, also when it is deleted today. */
    public Optional<ApplicationOwner> owner(String id) {
        return ID.matcher(id).matches() && Files.isRegularFile(data.applicationOwner(id))
                ? Optional.of(JsonFiles.read(data.applicationOwner(id), ApplicationOwner.class)) : Optional.empty();
    }

    public synchronized void saveOwner(String id, ApplicationOwner owner) {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not an application ID");
        }
        JsonFiles.write(data.applicationOwner(id), owner);
    }

    /** One after another, because two writers would share one temporary file. */
    public synchronized void save(String id, String configuration) {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not an application ID");
        }
        JsonFiles.writeText(data.application(id), configuration);
    }

    /** The owner stays, see {@link ApplicationOwner}. */
    public synchronized void delete(String id) {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not an application ID");
        }
        try {
            Files.deleteIfExists(data.application(id));
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + data.application(id), e);
        }
    }
}
