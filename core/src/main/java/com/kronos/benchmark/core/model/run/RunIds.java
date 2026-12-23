package com.kronos.benchmark.core.model.run;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Run IDs such as 20261216-101500-a1b2c3. Sorting them as text sorts them by time. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RunIds {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
    private static final Pattern FORMAT = Pattern.compile("\\d{8}-\\d{6}-[0-9a-f]{6}");
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String create(Instant now) {
        byte[] suffix = new byte[3];
        RANDOM.nextBytes(suffix);
        return TIME.format(now) + "-" + HexFormat.of().formatHex(suffix);
    }

    /** Run IDs become folder names, so nothing else may pass. */
    public static boolean isValid(String text) {
        return FORMAT.matcher(text).matches();
    }

    /** When the run was created, to the second. */
    public static Instant time(String runId) {
        return TIME.parse(runId.substring(0, 15), Instant::from);
    }
}
