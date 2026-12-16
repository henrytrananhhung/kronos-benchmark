package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.worker.exception.ParticipantException;
import java.util.ArrayList;
import java.util.List;

/**
 * The price of the official presets: USD 10 for every reservation. Comparing the seed with the audit is not enough,
 * because an application that charges a wrong price everywhere would agree with itself. A trial may use any price.
 */
public final class OfficialPrice {

    private static final String CURRENCY = "USD";
    private static final int DECIMALS = 2;
    private static final long MINOR = 1_000;

    private OfficialPrice() {
    }

    /** Checks what the configuration alone already shows, so that nothing is started in vain. */
    public static void check(Preset preset, MoneySettings money) {
        if (!preset.isOfficial()) {
            return;
        }
        List<ValidationIssue> issues = new ArrayList<>();
        if (!money.currency().equals(CURRENCY)) {
            issues.add(ValidationIssue.error("/money/currency", "The official presets need " + CURRENCY,
                    "Only the trial preset allows other currencies"));
        }
        if (money.decimals() != DECIMALS) {
            issues.add(ValidationIssue.error("/money/decimals", "The official presets need " + DECIMALS + " decimals",
                    "One US dollar has 100 minor units"));
        }
        if (!issues.isEmpty()) {
            throw new InvalidConfigurationException(issues);
        }
    }

    /** Checks the price that the application announces in its seed answer. */
    public static void check(Preset preset, long priceMinor) {
        if (preset.isOfficial() && priceMinor != MINOR) {
            throw new ParticipantException("The official presets need a price of USD 10.00 (" + MINOR
                    + " minor units), but the seed has " + priceMinor + " minor units");
        }
    }
}
