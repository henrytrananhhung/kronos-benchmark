package com.kronos.benchmark.core.validator;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;

/**
 * Where a base URL leads: scheme, host and port, without the path. Two base URLs with the same origin reach the same
 * server.
 *
 * @param host in lower case
 * @param port never missing: the standard port of the scheme when the base URL names none
 */
public record TargetOrigin(String scheme, String host, int port) {

    private static final int HTTPS_PORT = 443;
    private static final int HTTP_PORT = 80;

    /** Empty when the text is no http or https address with a host name and nothing else before its path. */
    public static Optional<TargetOrigin> of(String baseUrl) {
        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (uri.getScheme() == null || uri.getHost() == null || uri.getRawUserInfo() != null) {
            return Optional.empty();
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            return Optional.empty();
        }
        int standard = scheme.equals("https") ? HTTPS_PORT : HTTP_PORT;
        return Optional.of(new TargetOrigin(scheme, uri.getHost().toLowerCase(Locale.ROOT),
                uri.getPort() == -1 ? standard : uri.getPort()));
    }

    public boolean isStandardHttps() {
        return scheme.equals("https") && port == HTTPS_PORT;
    }

    /** For example https://parking.example.org, or http://mock:8080. */
    @Override
    public String toString() {
        boolean standard = port == (scheme.equals("https") ? HTTPS_PORT : HTTP_PORT);
        return scheme + "://" + host + (standard ? "" : ":" + port);
    }
}
