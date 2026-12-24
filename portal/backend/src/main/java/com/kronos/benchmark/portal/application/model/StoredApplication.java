package com.kronos.benchmark.portal.application.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

/**
 * @param configuration JSON text
 * @param owner         who created it, or null when that is not known: then only administrators may use it
 */
public record StoredApplication(String id, String configuration, Instant updatedAt, String owner) {

    /** Changes with every change of the text. Whoever saves names the revision that was changed. */
    public String revision() {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(configuration.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
