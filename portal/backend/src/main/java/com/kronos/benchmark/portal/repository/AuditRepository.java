package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.portal.model.AuditEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.springframework.stereotype.Repository;

/** Appends changes of people to the portal's audit, one line each. Lines are never changed or removed. */
@Repository
public class AuditRepository {

    private final DataLayout data;

    AuditRepository(DataLayout data) {
        this.data = data;
    }

    /** One after another, so that two lines never mix. A line that cannot be written fails the request. */
    public synchronized void append(AuditEntry entry) {
        Path file = data.portalAudit(YearMonth.from(entry.at().atZone(ZoneOffset.UTC)));
        String line = JsonMappers.standard().writeValueAsString(entry) + "\n";
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new KronosException("Cannot write the audit " + file, e);
        }
    }
}
