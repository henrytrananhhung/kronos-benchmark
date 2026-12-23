package com.kronos.benchmark.worker.run;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Makes login headers invalid, but keeps their form, so that an application has to look at the value itself. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ChangedLogin {

    /** A scheme such as "Bearer " in front of the value. */
    private static final Pattern SCHEME = Pattern.compile("^([A-Za-z]+ +)(.+)$", Pattern.DOTALL);
    /** Header and content of a signed token (JWT). Its third part is the signature. */
    private static final Pattern SIGNED = Pattern.compile("^([\\w-]+\\.[\\w-]+\\.)([\\w-]+)$");

    static Map<String, String> of(Map<String, String> headers) {
        Map<String, String> changed = new LinkedHashMap<>();
        headers.forEach((name, value) -> changed.put(name, change(value)));
        return changed;
    }

    /**
     * Only the signature of a signed token is changed, so an application that reads the user without checking the
     * signature is found. Everything else is changed completely, because it is not known which part is the secret.
     */
    private static String change(String value) {
        Matcher scheme = SCHEME.matcher(value);
        String kept = scheme.matches() ? scheme.group(1) : "";
        String secret = value.substring(kept.length());
        Matcher signed = SIGNED.matcher(secret);
        if (signed.matches()) {
            kept += signed.group(1);
            secret = signed.group(2);
        }
        return kept + next(secret);
    }

    /** The next letter or digit for every letter and digit, so none of them stays the same. */
    private static String next(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (char letter : text.toCharArray()) {
            result.append(switch (letter) {
                case 'z' -> 'a';
                case 'Z' -> 'A';
                case '9' -> '0';
                default -> letter < 128 && Character.isLetterOrDigit(letter) ? (char) (letter + 1) : letter;
            });
        }
        return result.toString();
    }
}
