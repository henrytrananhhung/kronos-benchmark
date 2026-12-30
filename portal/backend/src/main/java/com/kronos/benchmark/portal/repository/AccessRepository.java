package com.kronos.benchmark.portal.repository;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.model.access.AccessList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The administrators of a shared deployment and the optional limit of runs: {@code access.json}, which the deployment
 * writes from its configuration with {@code kronosctl admins}. Participants come from the IAP policy through the monitor
 * ({@link ParticipantDirectory}, decision 107), except while the file still lists the participants of older versions:
 * then those are admitted, until {@code kronosctl participants-from-iam} removes the list once the monitor has read the
 * same people from Google Cloud. It is read again when it changes, so no restart is needed, and somebody who was removed
 * is refused at the next request. A missing or unreadable file lets nobody in.
 */
@Repository
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AccessRepository {

    private static final JsonMapper JSON = JsonMappers.standard();
    private static final long MISSING = -2;

    private final PortalProperties properties;
    private Loaded loaded = new Loaded(null, -1, AccessList.NOBODY);

    public synchronized AccessList load() {
        Path file = properties.auth().accessFile();
        FileTime modified;
        long size;
        try {
            modified = Files.getLastModifiedTime(file);
            size = Files.size(file);
        } catch (IOException e) {
            if (loaded.size != MISSING) {
                LOG.warn("The access file {} cannot be read, so nobody can sign in", file);
            }
            loaded = new Loaded(null, MISSING, AccessList.NOBODY);
            return AccessList.NOBODY;
        }
        if (modified.equals(loaded.modified) && size == loaded.size) {
            return loaded.access;
        }
        AccessList access;
        try {
            Document document = JSON.readValue(file.toFile(), Document.class);
            access = AccessList.of(document.admins(), document.participants(), document.maxRunsPerDay());
            LOG.info("Access file read: {} administrator(s){}", access.admins().size(), access.listsParticipants()
                    ? ", " + access.participants().size() + " participant(s) until the switch to the IAP policy" : "");
        } catch (JacksonException e) {
            LOG.warn("The access file {} is not valid JSON, so nobody can sign in", file);
            access = AccessList.NOBODY;
        }
        loaded = new Loaded(modified, size, access);
        return access;
    }

    /** The file as it is written. Further fields are allowed. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Document(List<String> admins, List<String> participants, Integer maxRunsPerDay) {
    }

    private record Loaded(FileTime modified, long size, AccessList access) {
    }
}
