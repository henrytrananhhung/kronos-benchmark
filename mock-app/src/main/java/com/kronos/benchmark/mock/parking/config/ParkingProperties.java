package com.kronos.benchmark.mock.parking.config;

import com.kronos.benchmark.mock.parking.model.Fault;
import com.kronos.benchmark.mock.parking.model.Processing;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Settings of the parking application. See application.yaml for their meaning. */
@Validated
@ConfigurationProperties("mock")
public record ParkingProperties(
        @Min(1) int spaces,
        @Min(1) long priceMinor,
        @NotBlank String currency,
        @NotNull LocalTime openingTime,
        @NotNull ZoneId zone,
        String ordinaryUserToken,
        Processing processing,
        Duration processingDelay,
        @Min(0) int processingPerSecond,
        Set<Fault> faults) {

    public ParkingProperties {
        processing = processing == null ? Processing.SYNCHRONOUS : processing;
        processingDelay = processingDelay == null ? Duration.ZERO : processingDelay;
        faults = faults == null ? Set.of() : Set.copyOf(faults);
    }

    /** Leaves out the token. */
    @Override
    public String toString() {
        return "ParkingProperties[spaces=" + spaces + ", processing=" + processing + ", faults=" + faults + "]";
    }
}
