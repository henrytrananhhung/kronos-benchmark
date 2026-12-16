package com.kronos.benchmark.portal.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
 * @param demo         the demo with one click. Off unless it is switched on, as for a shared deployment
 */
@Validated
@ConfigurationProperties("portal")
public record PortalProperties(
        @NotNull Path dataDirectory, @NotNull Path secretsDirectory, @NotEmpty Set<String> allowedHosts,
        @NotNull @Valid Demo demo) {

    /**
     * @param enabled whether the portal may create the demo application
     * @param key     the management key of the local mock. It is never sent to the browser or written to a log
     * @param baseUrl the only address for which the key is used: the trusted local mock
     */
    public record Demo(boolean enabled, String key, @NotBlank String baseUrl) {

        @Override
        public String toString() {
            return "Demo[enabled=" + enabled + ", key=" + (key == null || key.isBlank() ? "none" : "***")
                    + ", baseUrl=" + baseUrl + "]";
        }
    }
}
