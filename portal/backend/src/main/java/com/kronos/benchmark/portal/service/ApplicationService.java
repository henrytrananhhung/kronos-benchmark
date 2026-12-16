package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.dto.response.ApplicationResponse;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.StoredApplication;
import com.kronos.benchmark.portal.repository.ApplicationRepository;
import com.kronos.benchmark.portal.repository.ManagementKeyRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Saves and checks the configurations of applications. */
@Service
public class ApplicationService {

    private final ApplicationRepository applications;
    private final ManagementKeyRepository keys;
    private final ConfigurationReader reader = new ConfigurationReader();

    ApplicationService(ApplicationRepository applications, ManagementKeyRepository keys) {
        this.applications = applications;
        this.keys = keys;
    }

    public List<ApplicationSummary> findAll() {
        return applications.findAll().stream().map(stored -> describe(stored).summary()).toList();
    }

    public ApplicationResponse find(String id) {
        return describe(stored(id));
    }

    /**
     * Saves a configuration. Mistakes in its meaning are allowed, so that unfinished work can be kept. Its structure
     * must be right: unknown fields could hold credentials, and those must not reach the shared volume.
     */
    public ApplicationResponse save(String id, String configuration) {
        ConfigurationReader.Checked checked = reader.check(configuration);
        if (!checked.wellFormed()) {
            throw PortalException.invalidConfiguration("The configuration was not saved", checked.issues());
        }
        if (!applicationField(checked.document(), "id").equals(id)) {
            throw PortalException.invalid("OTHER_ID", "The configuration belongs to another application ID");
        }
        applications.save(id, configuration);
        return find(id);
    }

    public void saveKey(String id, String key) {
        if (!HeaderRules.isValidValue(key)) {
            throw PortalException.invalid("INVALID_KEY", "The key has characters that are not allowed in a header");
        }
        keys.save(id, describe(stored(id)).summary().baseUrl(), key);
    }

    /** A configuration that can be used for a benchmark. */
    public ConfigurationReader.Loaded requireReady(String id) {
        ConfigurationReader.Loaded loaded;
        try {
            loaded = reader.read(stored(id).configuration());
        } catch (InvalidConfigurationException e) {
            throw PortalException.invalidConfiguration("Correct the configuration under My App first", e.issues());
        }
        if (!keys.isSaved(id, loaded.configuration().application().baseUrl())) {
            throw PortalException.invalid("NO_KEY", "Enter the management key for this address under My App first");
        }
        return loaded;
    }

    private StoredApplication stored(String id) {
        return applications.find(id).orElseThrow(() -> PortalException.notFound("This application"));
    }

    private ApplicationResponse describe(StoredApplication stored) {
        ConfigurationReader.Checked checked = reader.check(stored.configuration());
        String baseUrl = applicationField(checked.document(), "baseUrl");
        ApplicationSummary summary = new ApplicationSummary(stored.id(), applicationField(checked.document(), "name"),
                baseUrl, stored.updatedAt(), checked.issues().stream().noneMatch(ValidationIssue::isError),
                keys.isSaved(stored.id(), baseUrl));
        return new ApplicationResponse(summary, stored.configuration(), checked.issues());
    }

    private static String applicationField(JsonNode document, String name) {
        return document.path("application").path(name).asString("");
    }
}
