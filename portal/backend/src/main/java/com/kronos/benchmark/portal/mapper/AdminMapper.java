package com.kronos.benchmark.portal.mapper;

import com.kronos.benchmark.core.model.access.AccessAuditEntry;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse;
import com.kronos.benchmark.portal.dto.response.AuditLine;
import com.kronos.benchmark.portal.model.AuditEntry;
import com.kronos.benchmark.portal.repository.ParticipantDirectory.Freshness;
import java.time.Instant;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** What the access page of the administrators shows. */
@Mapper(config = MappingRules.class)
public interface AdminMapper {

    List<AuditLine> toPortalLines(List<AuditEntry> entries);

    List<AuditLine> toMonitorLines(List<AccessAuditEntry> entries);

    @Mapping(target = "source", constant = "PORTAL")
    AuditLine toLine(AuditEntry entry);

    /** The monitor changes who may enter Kronos, never an application. */
    @Mapping(target = "source", constant = "MONITOR")
    @Mapping(target = "applicationId", ignore = true)
    AuditLine toLine(AccessAuditEntry entry);

    AdminAccessResponse.Policy toPolicy(ParticipantSnapshot snapshot, Freshness freshness, Instant monitorSeenAt);
}
