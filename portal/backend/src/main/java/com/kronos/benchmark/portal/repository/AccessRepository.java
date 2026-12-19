package com.kronos.benchmark.portal.repository;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.portal.config.PortalProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who may use a shared deployment: {@code access.json}, which an administrator edits on the VM. It is read again when it
 * changes, so no restart is needed. A missing or unreadable file lets nobody in.
 */
@Repository
public class AccessRepository {

    private static final Logger LOG = LoggerFactory.getLogger(AccessRepository.class);
    private static final JsonMapper JSON = JsonMappers.standard();
    private static final long MISSING = -2;

    private final Path file;
    private Loaded loaded = new Loaded(null, -1, Access.NOBODY);

    public AccessRepository(PortalProperties properties) {
        this.file = properties.auth().accessFile();
    }

    public synchronized Access load() {
        FileTime modified;
        long size;
        try {
            modified = Files.getLastModifiedTime(file);
            size = Files.size(file);
        } catch (IOException e) {
            if (loaded.size != MISSING) {
                LOG.warn("The access file {} cannot be read, so nobody can sign in", file);
            }
            loaded = new Loaded(null, MISSING, Access.NOBODY);
            return Access.NOBODY;
        }
        if (modified.equals(loaded.modified) && size == loaded.size) {
            return loaded.access;
        }
        Access access;
        try {
            access = Access.of(JSON.readValue(file.toFile(), Document.class));
            LOG.info("Access file read: {} administrator(s)", access.admins().size());
        } catch (JacksonException e) {
            LOG.warn("The access file {} is not valid JSON, so nobody can sign in", file);
            access = Access.NOBODY;
        }
        loaded = new Loaded(modified, size, access);
        return access;
    }

    /** The file as an administrator writes it. Further fields are allowed, for later checkpoints. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Document(List<String> admins) {
    }

    /** @param admins Google accounts in lower case */
    public record Access(Set<String> admins) {

        static final Access NOBODY = new Access(Set.of());

        static Access of(Document document) {
            List<String> admins = document.admins() == null ? List.of() : document.admins();
            return new Access(admins.stream()
                    .filter(email -> email != null && !email.isBlank())
                    .map(email -> email.trim().toLowerCase(Locale.ROOT))
                    .collect(Collectors.toUnmodifiableSet()));
        }

        public boolean isAdmin(String email) {
            return admins.contains(email);
        }
    }

    private record Loaded(FileTime modified, long size, Access access) {
    }
}
