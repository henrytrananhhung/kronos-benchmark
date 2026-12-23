package com.kronos.benchmark.core.validator;

import java.util.Locale;
import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Headers that participants may not set, because they change how or where a request is sent. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class HeaderRules {

    private static final int MAX_VALUE_LENGTH = 8_192;
    private static final Set<String> TECHNICAL = Set.of(
            "host", "connection", "keep-alive", "transfer-encoding", "te", "trailer", "upgrade", "expect", "cookie",
            "forwarded", "x-serverless-authorization");
    private static final Set<String> TECHNICAL_PREFIXES = Set.of("content-", "proxy-", "x-forwarded-", "x-kronos-");

    /** Headers that neither templates nor login data may contain. */
    public static boolean isTechnical(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return TECHNICAL.contains(lower) || TECHNICAL_PREFIXES.stream().anyMatch(lower::startsWith);
    }

    /** Headers that only the user's login data may set. */
    public static boolean isLogin(String name) {
        return name.equalsIgnoreCase("Authorization");
    }

    /** Whether the value is safe to send. Line breaks could smuggle in further headers. */
    public static boolean isValidValue(String value) {
        return !value.isBlank()
                && value.length() <= MAX_VALUE_LENGTH
                && value.chars().allMatch(c -> c == '\t' || (c >= 0x20 && c < 0x7F));
    }
}
