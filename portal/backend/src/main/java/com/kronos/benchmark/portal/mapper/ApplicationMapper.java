package com.kronos.benchmark.portal.mapper;

import com.kronos.benchmark.portal.dto.response.ApplicationAccess;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary;
import com.kronos.benchmark.portal.model.ApplicationOwner;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.model.TargetApproval;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** What the files say about an application, as the browser gets it. */
@Mapper(config = MappingRules.class)
public interface ApplicationMapper {

    ApplicationSummary.Sharing toSharing(ApplicationOwner owner);

    ApplicationAccess toAccess(ApplicationOwner owner, List<String> candidates);

    @Mapping(target = "status", constant = "APPROVED")
    ApplicationSummary.Target toApprovedTarget(TargetApproval approval);

    @Mapping(target = "verdict", source = "run.status.verdict")
    ApplicationSummary.LastRun toLastRun(RunRecord run, boolean outdated);
}
