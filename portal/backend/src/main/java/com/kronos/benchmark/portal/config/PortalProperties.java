package com.kronos.benchmark.portal.config;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the portal.
 *
 * @param allowedHosts host names under which the portal answers
 */
@Validated
@ConfigurationProperties("portal")
public record PortalProperties(
        @NotNull Path dataDirectory, @NotNull Path secretsDirectory, @NotEmpty Set<String> allowedHosts) {
}
