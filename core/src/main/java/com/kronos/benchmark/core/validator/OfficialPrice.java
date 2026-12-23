package com.kronos.benchmark.core.validator;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.exception.SeedResponseException;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * The price of the official presets: USD 10 for every reservation. Comparing the seed with the audit is not enough,
 * because an application that charges a wrong price everywhere would agree with itself. A trial may use any price.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OfficialPrice {

    /** Checks what the configuration alone already shows, so that nothing is started in vain. */
    public static void check(Preset preset, MoneySettings money) {
        if (!preset.isOfficial()) {
            return;
        }
        List<ValidationIssue> issues = new ArrayList<>();
        if (!money.currency().equals(ParkingBenchmark.CURRENCY)) {
            issues.add(ValidationIssue.error("/money/currency",
                    "The official presets need " + ParkingBenchmark.CURRENCY,
                    "Only the trial preset allows other currencies"));
        }
        if (money.decimals() != ParkingBenchmark.DECIMALS) {
            issues.add(ValidationIssue.error("/money/decimals",
                    "The official presets need " + ParkingBenchmark.DECIMALS + " decimals",
                    "One US dollar has 100 minor units"));
        }
        if (!issues.isEmpty()) {
            throw new InvalidConfigurationException(issues);
        }
    }

    /** Checks the price that the application announces in its seed answer. */
    public static void check(Preset preset, long priceMinor) {
        if (preset.isOfficial() && priceMinor != ParkingBenchmark.PRICE_MINOR) {
            throw new SeedResponseException("The official presets need a price of USD 10.00 ("
                    + ParkingBenchmark.PRICE_MINOR + " minor units), but the seed has " + priceMinor + " minor units");
        }
    }
}
