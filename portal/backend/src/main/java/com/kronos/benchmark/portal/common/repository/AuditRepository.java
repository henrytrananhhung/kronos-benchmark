package com.kronos.benchmark.portal.common.repository;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.common.model.AuditEntry;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Appends changes of people to the portal's audit, one line each. Lines are never changed or removed. */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AuditRepository {

    private final DataLayout data;

    /** One after another, so that two lines never mix. A line that cannot be written fails the request. */
    public synchronized void append(AuditEntry entry) {
        JsonFiles.appendLine(data.portalAudit(YearMonth.from(entry.at().atZone(ZoneOffset.UTC))), entry);
    }

    /** The lines of one month; unreadable ones are left out. */
    public List<AuditEntry> read(YearMonth month) {
        return JsonFiles.readLines(data.portalAudit(month), AuditEntry.class);
    }
}
