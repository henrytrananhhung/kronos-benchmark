package com.kronos.benchmark.portal.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the portal.
 *
 * @param allowedHosts host names under which the portal answers
 * @param demo         the demos with one click. Off unless it is switched on, as for a shared deployment
 * @param auth         who is using the portal
 * @param monitoring   measurements of Google Cloud for the reports. Off unless a monitor runs beside the portal
 */
@Validated
@ConfigurationProperties("portal")
public record PortalProperties(
        @NotNull Path dataDirectory, @NotNull Path secretsDirectory, @NotEmpty Set<String> allowedHosts,
        @NotNull @Valid Demo demo, @NotNull @Valid Auth auth, @NotNull @Valid Monitoring monitoring) {

    /** {@code LOCAL}: one person on this computer, without login. {@code IAP}: Google sign-in behind Identity-Aware Proxy. */
    public enum AuthMode { LOCAL, IAP }

    /**
     * @param mode        how the user is known
     * @param iapAudience with IAP: the audience of the IAP token, {@code /projects/<number>/global/backendServices/<id>}
     * @param accessFile  with IAP: who may use the portal. Read again when it changes, so no restart is needed
     * @param iapKeys     with IAP: Google's public keys for the token
     */
    public record Auth(@NotNull AuthMode mode, String iapAudience, Path accessFile, @NotNull URI iapKeys) {

        public Auth {
            if (mode == AuthMode.IAP && (iapAudience == null || iapAudience.isBlank() || accessFile == null)) {
                throw new IllegalArgumentException(
                        "With IAP sign-in, KRONOS_IAP_AUDIENCE and KRONOS_ACCESS_FILE must be set");
            }
        }
    }

    /**
     * @param enabled        whether runs ask the monitor for measurements, and owners can name their infrastructure
     * @param serviceAccount the account of Kronos that the owner of a project allows to read
     */
    public record Monitoring(boolean enabled, String serviceAccount) {

        public Monitoring {
            if (enabled && (serviceAccount == null || serviceAccount.isBlank())) {
                throw new IllegalArgumentException("With monitoring, KRONOS_MONITORING_ACCOUNT must be set");
            }
        }
    }

    /**
     * @param enabled whether the portal may create the demo applications
     * @param key     the management key of the local mocks, used only for the addresses in their published examples. It
     *                is never sent to the browser or written to a log
     */
    public record Demo(boolean enabled, String key) {

        @Override
        public String toString() {
            return "Demo[enabled=" + enabled + ", key=" + (key == null || key.isBlank() ? "none" : "***") + "]";
        }
    }
}
