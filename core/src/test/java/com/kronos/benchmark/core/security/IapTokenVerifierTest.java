package com.kronos.benchmark.core.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.InvalidTokenException;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class IapTokenVerifierTest {

    private static final String AUDIENCE = "/projects/123/global/backendServices/456";
    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    private static ECKey googleKey;
    private static ECKey otherKeySameId;
    private static IapTokenVerifier verifier;

    @BeforeAll
    static void keys() throws JOSEException {
        googleKey = new ECKeyGenerator(Curve.P_256).keyID("google-1").generate();
        otherKeySameId = new ECKeyGenerator(Curve.P_256).keyID("google-1").generate();
        verifier = new IapTokenVerifier(new ImmutableJWKSet<>(new JWKSet(googleKey.toPublicJWK())), AUDIENCE,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issuer("https://cloud.google.com/iap")
                .audience(AUDIENCE)
                .subject("accounts.google.com:1234567890")
                .claim("email", "Admin@Example.com")
                .issueTime(Date.from(NOW.minusSeconds(60)))
                .expirationTime(Date.from(NOW.plus(Duration.ofMinutes(9))));
    }

    private static String token(UnaryOperator<JWTClaimsSet.Builder> change) throws JOSEException {
        return sign(new ECDSASigner(googleKey), JWSAlgorithm.ES256, googleKey.getKeyID(), change.apply(claims()).build());
    }

    private static String sign(JWSSigner signer, JWSAlgorithm algorithm, String keyId, JWTClaimsSet claims)
            throws JOSEException {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(algorithm).keyID(keyId).build(), claims);
        jwt.sign(signer);
        return jwt.serialize();
    }

    @Test
    void acceptsATokenOfIapForThisService() throws JOSEException {
        IapIdentity identity = verifier.verify(token(claims -> claims));

        assertThat(identity.email()).isEqualTo("admin@example.com");
        assertThat(identity.subject()).isEqualTo("accounts.google.com:1234567890");
    }

    @Test
    void acceptsSmallClockDifferences() throws JOSEException {
        assertThat(verifier.verify(token(claims -> claims.issueTime(Date.from(NOW.plusSeconds(20)))
                .expirationTime(Date.from(NOW.minusSeconds(20)))))).isNotNull();
    }

    @Test
    void refusesAnExpiredToken() {
        assertRefused(() -> token(claims -> claims.expirationTime(Date.from(NOW.minusSeconds(31)))));
    }

    @Test
    void refusesATokenIssuedInTheFuture() {
        assertRefused(() -> token(claims -> claims.issueTime(Date.from(NOW.plusSeconds(120)))));
    }

    @Test
    void refusesATokenForAnotherBackendService() {
        assertRefused(() -> token(claims -> claims.audience("/projects/123/global/backendServices/999")));
    }

    @Test
    void refusesAnotherIssuer() {
        assertRefused(() -> token(claims -> claims.issuer("https://accounts.google.com")));
    }

    @Test
    void refusesATokenWithoutEmailOrSubject() {
        assertRefused(() -> token(claims -> claims.claim("email", null)));
        assertRefused(() -> token(claims -> claims.claim("email", " ")));
        assertRefused(() -> token(claims -> claims.subject(null)));
    }

    @Test
    void refusesASignatureByAnotherKeyUnderGooglesKeyId() {
        assertRefused(() -> sign(new ECDSASigner(otherKeySameId), JWSAlgorithm.ES256, "google-1", claims().build()));
    }

    @Test
    void refusesAnUnknownKeyId() {
        assertRefused(() -> sign(new ECDSASigner(googleKey), JWSAlgorithm.ES256, "unknown", claims().build()));
    }

    @Test
    void refusesOtherAlgorithms() {
        assertRefused(() -> sign(new MACSigner(new byte[32]), JWSAlgorithm.HS256, "google-1", claims().build()));
        assertRefused(() -> sign(new RSASSASigner(new RSAKeyGenerator(2048).generate()), JWSAlgorithm.RS256,
                "google-1", claims().build()));
    }

    @Test
    void refusesAnUnsignedOrBrokenToken() throws JOSEException {
        String unsigned = new com.nimbusds.jwt.PlainJWT(claims().build()).serialize();
        String valid = token(claims -> claims);

        assertRefused(() -> unsigned);
        assertRefused(() -> "not-a-token");
        assertRefused(() -> valid.substring(0, valid.length() - 4) + "AAAA");
    }

    private interface TokenSource {
        String get() throws JOSEException;
    }

    private static void assertRefused(TokenSource token) {
        assertThatThrownBy(() -> verifier.verify(token.get()))
                .isInstanceOf(InvalidTokenException.class);
    }
}
