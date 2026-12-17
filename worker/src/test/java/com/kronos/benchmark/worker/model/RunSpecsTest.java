package com.kronos.benchmark.worker.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.configuration.MoneySettings.Unit;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.worker.TestData;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

class RunSpecsTest {

    private static RunSpec create(RunOptions options) {
        return RunSpecs.create(
                new RunRequest("1", "run-1", Instant.EPOCH, Preset.FULL, options,
                        JsonMappers.standard().createObjectNode()),
                new MoneySettings("USD", 2, Unit.MAJOR), 7);
    }

    @Test
    @DisplayName("every user starts with USD 100, unless the run asks for another amount")
    void openingBalance() {
        assertThat(create(null).openingBalanceMinor()).isEqualTo(10_000);
        assertThat(create(new RunOptions(null, null, null, null, null, new BigDecimal("25.50"), null, null, null))
                .openingBalanceMinor()).isEqualTo(2_550);
    }

    @Test
    @DisplayName("every run names its benchmark and version, and the file fits the published schema")
    void definition() {
        RunSpec spec = RunSpecs.create(
                new RunRequest("1", "run-1", Instant.EPOCH, Preset.TRIAL, null,
                        JsonMappers.standard().readTree(TestData.text("standard-seed"))),
                new MoneySettings("USD", 2, Unit.MAJOR), 7);
        ObjectNode file = JsonMappers.standard().valueToTree(spec);

        assertThat(file.at("/benchmark/id").asString()).isEqualTo("parking-reservation");
        assertThat(file.at("/benchmark/version").asString()).isEqualTo("1");
        assertThat(ContractSchema.RUN_SPEC.validate(file)).isEmpty();

        file.remove("benchmark");
        assertThat(ContractSchema.RUN_SPEC.validate(file)).as("an older file").isEmpty();
        file.putObject("benchmark").put("id", "parking-reservation");
        assertThat(ContractSchema.RUN_SPEC.validate(file)).as("a definition without a version").isNotEmpty();
    }

    @Test
    @DisplayName("the full benchmark is the official race and one official sustained execution")
    void full() {
        assertThat(create(null).workloads()).extracting(Workload::id).containsExactly("race", "sustained-1");
        assertThat(create(null).workloads()).extracting(Workload::spaces).containsOnly(80);
    }
}
