package com.kronos.benchmark.portal.access;

import com.kronos.benchmark.core.model.access.AccessAuditEntry;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.portal.access.ParticipantDirectory.Freshness;
import com.kronos.benchmark.portal.access.dto.AdminAccessResponse;
import com.kronos.benchmark.portal.access.dto.AuditLine;
import com.kronos.benchmark.portal.common.audit.AuditEntry;
import com.kronos.benchmark.portal.common.mapper.MappingRules;
import java.time.Instant;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** What the access page of the administrators shows. */
@Mapper(config = MappingRules.class)
interface AdminMapper {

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
