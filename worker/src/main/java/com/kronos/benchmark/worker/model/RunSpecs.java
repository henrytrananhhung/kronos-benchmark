package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.core.money.MoneyConverter;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;



/** Turns what was asked for, in the portal or on the command line, into the exact workloads of a run. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RunSpecs {

    public static RunSpec create(RunRequest request, MoneySettings money, long randomSeed) {
        RunOptions options = request.options() == null ? RunOptions.DEFAULTS : request.options();
        BigDecimal balance =
                options.openingBalance() == null ? ParkingBenchmark.OPENING_BALANCE : options.openingBalance();
        MoneyConverter converter =
                new MoneyConverter(new MoneySettings(money.currency(), money.decimals(), MoneySettings.Unit.MAJOR));
        return new RunSpec("1", ParkingBenchmark.DEFINITION, request.runId(), request.requestedAt(), request.preset(),
                randomSeed, converter.toMinor(balance), Limits.PROPOSED, Workloads.of(request.preset(), options),
                request.configuration());
    }
}
