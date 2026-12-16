package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.money.MoneyConverter;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

/** Turns what was asked for, in the portal or on the command line, into the exact workloads of a run. */
public final class RunSpecs {

    private static final int OFFICIAL_VIRTUAL_USERS = 4_000;
    private static final BigDecimal OPENING_BALANCE = BigDecimal.valueOf(100);

    private RunSpecs() {
    }

    public static RunSpec create(RunRequest request, MoneySettings money, long randomSeed) {
        RunOptions options = request.options() == null ? RunOptions.DEFAULTS : request.options();
        options.check(request.preset());
        BigDecimal balance = options.openingBalance() == null ? OPENING_BALANCE : options.openingBalance();
        MoneyConverter converter =
                new MoneyConverter(new MoneySettings(money.currency(), money.decimals(), MoneySettings.Unit.MAJOR));
        return new RunSpec("1", request.runId(), request.requestedAt(), request.preset(), randomSeed,
                converter.toMinor(balance), Limits.PROPOSED, workloads(request, options), request.configuration());
    }

    private static List<Workload> workloads(RunRequest request, RunOptions options) {
        int official = or(options.maxVUs(), OFFICIAL_VIRTUAL_USERS);
        List<Workload> sustained =
                List.of(Workload.sustained("sustained-1", official), Workload.sustained("sustained-2", official));
        return switch (request.preset()) {
            case TRIAL -> List.of(trial(options));
            case RACE -> List.of(Workload.race());
            case SUSTAINED -> sustained;
            case FULL -> Stream.concat(Stream.of(Workload.race()), sustained.stream()).toList();
        };
    }

    private static Workload trial(RunOptions options) {
        int rate = or(options.ratePerSecond(), 20);
        int largest = or(options.maxVUs(), 2 * rate);
        int start = Math.min(largest, or(options.preAllocatedVUs(), Math.max(10, rate)));
        return Workload.trial(or(options.users(), 50), rate, or(options.durationSeconds(), 15), start, largest);
    }

    private static int or(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }
}
