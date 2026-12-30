package com.kronos.benchmark.portal.mapper;

import com.kronos.benchmark.portal.dto.application.ApplicationAccess;
import com.kronos.benchmark.portal.dto.application.ApplicationSummary;
import com.kronos.benchmark.portal.dto.application.ApplicationTarget;
import com.kronos.benchmark.portal.model.application.ApplicationOwner;
import com.kronos.benchmark.portal.model.application.TargetApproval;
import com.kronos.benchmark.portal.model.run.RunRecord;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** What the files say about an application, as the browser gets it. */
@Mapper(config = MappingRules.class)
public interface ApplicationMapper {

    ApplicationSummary.Sharing toSharing(ApplicationOwner owner);

    ApplicationAccess toAccess(ApplicationOwner owner, List<String> candidates);

    @Mapping(target = "status", constant = "APPROVED")
    ApplicationTarget toApprovedTarget(TargetApproval approval);

    @Mapping(target = "verdict", source = "run.status.verdict")
    ApplicationSummary.LastRun toLastRun(RunRecord run, boolean outdated);
}
