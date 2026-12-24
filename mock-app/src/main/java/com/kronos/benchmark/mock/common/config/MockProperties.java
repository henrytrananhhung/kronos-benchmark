package com.kronos.benchmark.mock.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the mock that no business specification owns: the management endpoints, the login headers, the delay and the
 * clock. A specification has a record of its own with the same prefix. See application.yaml for their meaning.
 */
@Validated
@ConfigurationProperties("mock")
public record MockProperties(
        String managementKey,
        boolean managementOpen,
        String managementHeader,
        @NotNull @Valid Paths paths,
        @NotNull String userTokenHeader,
        String userIdHeader,
        @NotNull Duration responseDelay,
        Duration clockOffset) {

    public record Paths(@NotBlank String seed, @NotBlank String audit, @NotBlank String cleanup) {
    }

    public MockProperties {
        userIdHeader = userIdHeader == null ? "" : userIdHeader;
        clockOffset = clockOffset == null ? Duration.ZERO : clockOffset;
    }

    /** An open mock has to be chosen. Without that choice, a missing key stops the start. */
    @AssertTrue(message = "Set MOCK_MANAGEMENT_KEY")
    public boolean isManagementProtected() {
        return managementOpen || managementKey != null && !managementKey.isBlank();
    }

    /** Whether the business APIs need a login. Without one, the user is named by the header userIdHeader. */
    public boolean userLogin() {
        return userIdHeader.isEmpty();
    }

    /** Leaves out the key. */
    @Override
    public String toString() {
        return "MockProperties[responseDelay=" + responseDelay + ", clockOffset=" + clockOffset + "]";
    }
}
