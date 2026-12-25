package com.kronos.benchmark.core.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.net.MalformedURLException;
import java.net.URI;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

/**
 * Checks the token that Identity-Aware Proxy adds to every request it lets through ({@code x-goog-iap-jwt-assertion}):
 * signed with ES256 by one of Google's published keys, issued by IAP for exactly this service, and current. Without this
 * check anyone who reached the portal or the launcher past IAP could claim any identity.
 */
public class IapTokenVerifier {

    public static final String HEADER = "x-goog-iap-jwt-assertion";
    static final String ISSUER = "https://cloud.google.com/iap";
    static final int CLOCK_SKEW_SECONDS = 30;
    private static final int TIMEOUT_MILLIS = 2_000;
    private static final int LARGEST_KEY_SET = 50 * 1024;

    private final DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
    private final Clock clock;

    public IapTokenVerifier(JWKSource<SecurityContext> keys, String audience, Clock clock) {
        this.clock = clock;
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.ES256, keys));
        DefaultJWTClaimsVerifier<SecurityContext> claims = new DefaultJWTClaimsVerifier<>(audience,
                new JWTClaimsSet.Builder().issuer(ISSUER).build(), Set.of("sub", "email", "exp", "iat")) {
            @Override
            protected Date currentTime() {
                return Date.from(clock.instant());
            }
        };
        claims.setMaxClockSkew(CLOCK_SKEW_SECONDS);
        processor.setJWTClaimsSetVerifier(claims);
    }

    /** Google's key set, fetched when first needed and cached by Nimbus, which also refreshes it. */
    public static IapTokenVerifier forGoogle(URI keys, String audience) {
        try {
            JWKSource<SecurityContext> source = JWKSourceBuilder
                    .create(keys.toURL(), new DefaultResourceRetriever(TIMEOUT_MILLIS, TIMEOUT_MILLIS, LARGEST_KEY_SET))
                    .build();
            return new IapTokenVerifier(source, audience, Clock.systemUTC());
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("The address of the IAP keys is not a URL", e);
        }
    }

    /**
     * @return the signed-in Google account
     * @throws InvalidTokenException with the reason, which never contains the token
     */
    public Identity verify(String token) {
        JWTClaimsSet claims;
        try {
            claims = processor.process(token, null);
        } catch (ParseException e) {
            throw new InvalidTokenException("not a signed token");
        } catch (BadJOSEException | JOSEException e) {
            throw new InvalidTokenException(e.getMessage());
        }
        Date issuedAt = claims.getIssueTime();
        if (issuedAt.toInstant().isAfter(clock.instant().plus(Duration.ofSeconds(CLOCK_SKEW_SECONDS)))) {
            throw new InvalidTokenException("issued in the future");
        }
        try {
            String email = claims.getStringClaim("email");
            if (email == null || email.isBlank()) {
                throw new InvalidTokenException("no email");
            }
            return new Identity(email.trim().toLowerCase(Locale.ROOT), claims.getSubject());
        } catch (ParseException e) {
            throw new InvalidTokenException("the email is not text");
        }
    }

    /** @param subject Google's stable ID of the account */
    public record Identity(String email, String subject) {
    }

    /** The token was missing, forged, expired or meant for another service. */
    public static class InvalidTokenException extends RuntimeException {

        InvalidTokenException(String reason) {
            super(reason);
        }
    }
}
