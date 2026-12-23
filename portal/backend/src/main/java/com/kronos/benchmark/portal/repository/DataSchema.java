package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.model.ApplicationOwner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Keeps the security of application roles across releases (decision 106). At the start it refuses data that a newer
 * portal wrote, rewrites sharing files of the older format, and then marks the data with its version. A rollback
 * compares that mark with the release it would start, see {@code kronosctl rollback}.
 */
@Component
public class DataSchema {

    /** Version 2: application roles, sharing with all participants and exclusions. Missing means version 1. */
    public static final int VERSION = 2;

    private static final Logger LOG = LoggerFactory.getLogger(DataSchema.class);

    DataSchema(DataLayout data) {
        int found = version(data);
        if (found > VERSION) {
            throw new KronosException("The data was written by a newer Kronos (data version " + found
                    + "), and this portal knows only version " + VERSION + ". It would ignore rules of the newer "
                    + "release. Deploy the newer release, or a fix of it");
        }
        if (found < VERSION) {
            int rewritten = migrate(data);
            JsonFiles.write(data.dataSchema(), Map.of("version", VERSION));
            LOG.info("Data marked as version {}; {} sharing file(s) of the older format rewritten", VERSION, rewritten);
        }
    }

    static int version(DataLayout data) {
        if (!Files.isRegularFile(data.dataSchema())) {
            return 1;
        }
        JsonNode version = JsonFiles.read(data.dataSchema(), JsonNode.class).path("version");
        if (!version.isInt() || version.asInt() < 1) {
            throw new KronosException("Cannot read the data version in " + data.dataSchema());
        }
        return version.asInt();
    }

    /** Every person in {@code sharedWith} becomes a runner, the role that the older format gave. */
    private static int migrate(DataLayout data) {
        Path folder = data.applicationOwners();
        if (!Files.isDirectory(folder)) {
            return 0;
        }
        int rewritten = 0;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                if (JsonFiles.read(file, JsonNode.class).has("sharedWith")) {
                    JsonFiles.write(file, JsonFiles.read(file, ApplicationOwner.class));
                    rewritten++;
                }
            }
        } catch (IOException e) {
            throw new KronosException("Cannot read " + folder, e);
        }
        return rewritten;
    }
}
