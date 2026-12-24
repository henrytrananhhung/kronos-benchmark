package com.kronos.benchmark.portal.integration.service;

import com.kronos.benchmark.core.builder.ManagementRequests;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.portal.integration.dto.ExampleResponse;
import com.kronos.benchmark.portal.integration.dto.IntegrationExampleResponse;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Shows participants what their seed, audit and cleanup endpoints receive, and a correct answer to each call. */
@Service
public class IntegrationExampleService {

    private static final ManagementPaths PATHS = ManagementPaths.STANDARD;

    private final List<IntegrationExampleResponse> examples;

    IntegrationExampleService(ExampleService configurations, PreviewService previews) {
        ExampleResponse standard = configurations.findAll().getFirst();
        String request = previews.preview(standard.configuration(), standard.seedResponse())
                .management().get("seed").body();
        List<IntegrationExampleResponse> all = new ArrayList<>();
        all.add(seed(null, request, "standard"));
        all.add(seed("no-login", request, "no-login"));
        for (String section : List.of("status", "reservations", "charges", "accounts", "operations")) {
            all.add(audit(section, null, "audit-" + section));
        }
        all.add(audit("status", "after-cleanup", "audit-status-after-cleanup"));
        all.add(audit("operations", "asynchronous", "audit-operations-asynchronous"));
        all.add(cleanup(null, "cleanup"));
        all.add(cleanup("in-progress", "cleanup-in-progress"));
        this.examples = List.copyOf(all);
    }

    public List<IntegrationExampleResponse> findAll() {
        return examples;
    }

    private static IntegrationExampleResponse seed(String variant, String request, String answer) {
        return new IntegrationExampleResponse("seed", null, variant, PATHS.seed(), request,
                ExampleService.resource("seed-responses/" + answer),
                ExampleService.resource("seed-responses/complete-" + answer));
    }

    private static IntegrationExampleResponse audit(String section, String variant, String answer) {
        return new IntegrationExampleResponse("audit", section, variant, PATHS.audit(),
                PreviewService.pretty(
                        ManagementRequests.audit(PreviewService.RUN_ID, PreviewService.BATCH_ID, section, null)),
                ExampleService.resource("management-answers/" + answer), null);
    }

    private static IntegrationExampleResponse cleanup(String variant, String answer) {
        return new IntegrationExampleResponse("cleanup", null, variant, PATHS.cleanup(),
                PreviewService.pretty(ManagementRequests.cleanup(PreviewService.RUN_ID, PreviewService.BATCH_ID)),
                ExampleService.resource("management-answers/" + answer), null);
    }
}
