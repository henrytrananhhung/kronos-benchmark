package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.builder.ManagementRequests;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.portal.dto.response.ExampleResponse;
import com.kronos.benchmark.portal.dto.response.IntegrationExampleResponse;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Shows participants what their seed, audit and cleanup endpoints receive, and a correct answer to each call. */
@Service
public class IntegrationExampleService {

    private final List<IntegrationExampleResponse> examples;

    IntegrationExampleService(ExampleService configurations, PreviewService previews) {
        ManagementPaths paths = ManagementPaths.STANDARD;
        ExampleResponse standard = configurations.findAll().getFirst();
        String seedRequest = previews.preview(standard.configuration(), standard.seedResponse())
                .management().get("seed").body();
        List<IntegrationExampleResponse> all = new ArrayList<>();
        all.add(new IntegrationExampleResponse("seed", null, paths.seed(), seedRequest, standard.seedResponse()));
        for (String section : List.of("status", "reservations", "charges", "accounts")) {
            all.add(new IntegrationExampleResponse("audit", section, paths.audit(),
                    PreviewService.pretty(ManagementRequests.audit(
                            PreviewService.RUN_ID, PreviewService.BATCH_ID, section, null)),
                    answer("audit-" + section)));
        }
        all.add(new IntegrationExampleResponse("cleanup", null, paths.cleanup(),
                PreviewService.pretty(
                        ManagementRequests.cleanup(PreviewService.RUN_ID, PreviewService.BATCH_ID)),
                answer("cleanup")));
        this.examples = List.copyOf(all);
    }

    public List<IntegrationExampleResponse> findAll() {
        return examples;
    }

    private static String answer(String name) {
        return ExampleService.resource("management-answers/" + name);
    }
}
