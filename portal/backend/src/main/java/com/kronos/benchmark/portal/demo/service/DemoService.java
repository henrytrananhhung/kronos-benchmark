package com.kronos.benchmark.portal.demo.service;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.portal.application.dto.ApplicationResponse;
import com.kronos.benchmark.portal.application.repository.ApplicationRepository;
import com.kronos.benchmark.portal.application.repository.ManagementKeyRepository;
import com.kronos.benchmark.portal.application.service.ApplicationService;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.exception.PortalException;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.kronos.benchmark.portal.demo.model.DemoMode;
import com.kronos.benchmark.portal.integration.service.ExampleService;
import java.util.Optional;
import org.springframework.stereotype.Service;
import tools.jackson.databind.node.ObjectNode;

/**
 * The demos with one click: a published example against its local mock, with the mocks' management key. The key comes
 * from the settings of the portal, is stored only for the address of that mock and never reaches the browser. A demo
 * never replaces an application or a key, and it starts nothing: neither a benchmark nor a mock.
 */
@Service
public class DemoService {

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

    /** Whether the demos can be created: they are switched on and their key can be read. */
    public boolean isAvailable() {
        return key().isPresent();
    }

    /** Creates a demo. One that exists is returned as it is, even when it was changed. */
    public synchronized ApplicationResponse open(DemoMode mode, CurrentUser user) {
        String id = mode.id();
        if (applications.find(id).isPresent()) {
            return service.find(id, user);
        }
        String key = key().orElseThrow(() -> PortalException.notFound("The demo with one click"));
        if (keys.exists(id)) {
            throw PortalException.conflict("DEMO_KEY_EXISTS",
                    "A management key for the application ID \"" + id + "\" exists already. It was not replaced");
        }
        ObjectNode configuration = (ObjectNode) JsonMappers.standard().readTree(ExampleService.resource(mode.example()));
        ObjectNode application = (ObjectNode) configuration.path("application");
        application.put("id", id).put("name", mode.displayName());
        service.save(id, JsonMappers.standard().writerWithDefaultPrettyPrinter().writeValueAsString(configuration),
                null, true, user);
        keys.save(id, application.path("baseUrl").asString(), key);
        return service.find(id, user);
    }

    private Optional<String> key() {
        String key = settings.key() == null ? "" : settings.key().strip();
        return !settings.enabled() || key.isEmpty() || !HeaderRules.isValidValue(key) ? Optional.empty() : Optional.of(key);
    }
}
