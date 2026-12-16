package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.dto.response.ApplicationResponse;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.repository.ApplicationRepository;
import com.kronos.benchmark.portal.repository.ManagementKeyRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import tools.jackson.databind.node.ObjectNode;

/**
 * The demo with one click: the standard example against the local mock, with the mock's management key. The key
 * comes from the settings of the portal, is stored only for the mock's address and never reaches the browser. The demo
 * never replaces an application or a key, and it starts nothing.
 */
@Service
public class DemoService {

    public static final String ID = "demo";
    private static final String NAME = "Demo: Kronos mock";
    private static final String EXAMPLE = "standard-seed";

    private final PortalProperties.Demo settings;
    private final ApplicationRepository applications;
    private final ManagementKeyRepository keys;
    private final ApplicationService service;

    DemoService(PortalProperties properties, ApplicationRepository applications, ManagementKeyRepository keys,
            ApplicationService service) {
        this.settings = properties.demo();
        this.applications = applications;
        this.keys = keys;
        this.service = service;
    }

    /** Whether the demo can be created: it is switched on and its key can be read. */
    public boolean isAvailable() {
        return key().isPresent();
    }

    /** Creates the demo. One that exists is returned as it is, even when it was changed. */
    public synchronized ApplicationResponse open() {
        if (applications.find(ID).isPresent()) {
            return service.find(ID);
        }
        String key = key().orElseThrow(() -> PortalException.notFound("The demo with one click"));
        if (keys.exists(ID)) {
            throw PortalException.conflict("DEMO_KEY_EXISTS",
                    "A management key for the application ID \"demo\" exists already. It was not replaced");
        }
        ObjectNode configuration = (ObjectNode) JsonMappers.standard().readTree(ExampleService.resource(EXAMPLE));
        ((ObjectNode) configuration.path("application"))
                .put("id", ID)
                .put("name", NAME)
                .put("baseUrl", settings.baseUrl());
        service.save(ID, JsonMappers.standard().writerWithDefaultPrettyPrinter().writeValueAsString(configuration));
        keys.save(ID, settings.baseUrl(), key);
        return service.find(ID);
    }

    private Optional<String> key() {
        String key = settings.key() == null ? "" : settings.key().strip();
        return !settings.enabled() || key.isEmpty() || !HeaderRules.isValidValue(key) ? Optional.empty() : Optional.of(key);
    }
}
