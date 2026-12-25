package com.kronos.benchmark.portal.access.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.core.security.IapTokenVerifier;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.access.repository.AccessRepository;
import com.kronos.benchmark.portal.access.repository.ParticipantDirectory;
import com.kronos.benchmark.portal.access.repository.TestRepositories;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class IdentityFilterTest {

    private static final String AUDIENCE = "/projects/1/global/backendServices/2";

    @TempDir
    private Path directory;

    private ECKey key;
    private Path accessFile;
    private IdentityFilter filter;

    @BeforeEach
    void setUp() throws JOSEException, IOException {
        key = new ECKeyGenerator(Curve.P_256).keyID("k").generate();
        accessFile = directory.resolve("access.json");
        Files.writeString(accessFile, "{\"admins\": [\"Admin@Example.com\"], \"later\": true}");
        // Participants come from the monitor's snapshot (decision 107); a fresh one without the people of these tests.
        JsonFiles.write(new DataLayout(directory.resolve("data")).participants(), new ParticipantSnapshot(Instant.now(),
                "BwY1", true, List.of("example.com"), List.of("anna@example.com"), List.of(), List.of(), null));
        filter = new IdentityFilter(AuthMode.IAP, new IapTokenVerifier(
                new ImmutableJWKSet<>(new JWKSet(key.toPublicJWK())), AUDIENCE, Clock.systemUTC()), access(),
                TestRepositories.participants(new DataLayout(directory.resolve("data"))), Clock.systemUTC());
    }

    private AccessRepository access() {
        PortalProperties properties = new PortalProperties(directory, directory, Set.of("localhost"),
                new PortalProperties.Demo(false, null), new PortalProperties.Auth(AuthMode.IAP, AUDIENCE, accessFile,
                URI.create("https://keys.invalid")), new PortalProperties.Monitoring(false, null));
        return TestRepositories.access(properties);
    }

    private String token(String email) throws JOSEException {
        Instant now = Instant.now();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("k").build(),
                new JWTClaimsSet.Builder().issuer("https://cloud.google.com/iap").audience(AUDIENCE)
                        .subject("accounts.google.com:1").claim("email", email)
                        .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600))).build());
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    private record Outcome(MockHttpServletResponse response, MockFilterChain chain, Object user) {
        boolean passed() {
            return chain.getRequest() != null;
        }
    }

    private Outcome call(IdentityFilter filter, String method, String path, String token)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (token != null) {
            request.addHeader(IapTokenVerifier.HEADER, token);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return new Outcome(response, chain, request.getAttribute(CurrentUser.ATTRIBUTE));
    }

    @Test
    void locallyEveryoneIsTheLocalAdministrator() throws Exception {
        Outcome outcome = call(new IdentityFilter(AuthMode.LOCAL, null, access(), null, Clock.systemUTC()), "GET", "/api/runs", null);

        assertThat(outcome.passed()).isTrue();
        assertThat(outcome.user()).isEqualTo(CurrentUser.LOCAL);
    }

    @Test
    void letsAnAdministratorIn() throws Exception {
        Outcome outcome = call(filter, "POST", "/api/runs", token("admin@example.com"));

        assertThat(outcome.passed()).isTrue();
        assertThat(outcome.user()).isEqualTo(new CurrentUser("admin@example.com", true));
    }

    @Test
    void refusesARequestWithoutToken() throws Exception {
        Outcome outcome = call(filter, "GET", "/api/me", null);

        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.response().getStatus()).isEqualTo(401);
        assertThat(outcome.response().getContentAsString()).contains("\"code\":\"SIGNED_OUT\"");
    }

    @Test
    void refusesAForgedToken() throws Exception {
        String forged = token("admin@example.com");
        ECKey attacker = new ECKeyGenerator(Curve.P_256).keyID("k").generate();
        SignedJWT jwt = SignedJWT.parse(forged);
        SignedJWT copy = new SignedJWT(jwt.getHeader(), jwt.getJWTClaimsSet());
        copy.sign(new ECDSASigner(attacker));

        Outcome outcome = call(filter, "GET", "/index.html", copy.serialize());

        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.response().getStatus()).isEqualTo(401);
    }

    @Test
    void refusesAGoogleAccountThatIsNotRegistered() throws Exception {
        Outcome outcome = call(filter, "GET", "/api/me", token("someone@example.com"));

        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.response().getStatus()).isEqualTo(403);
        assertThat(outcome.response().getContentAsString())
                .contains("\"code\":\"NOT_REGISTERED\"", "someone@example.com is not registered");
    }

    @Test
    void readsTheAccessFileAgainWhenItChanges() throws Exception {
        Files.writeString(accessFile, "{\"admins\": [\"other@example.com\"]}");
        Files.setLastModifiedTime(accessFile, FileTime.from(Instant.now().plusSeconds(5)));

        assertThat(call(filter, "GET", "/api/me", token("admin@example.com")).response().getStatus()).isEqualTo(403);
        assertThat(call(filter, "GET", "/api/me", token("other@example.com")).passed()).isTrue();
    }

    @Test
    void letsNobodyInWithoutAReadableAccessFile() throws Exception {
        Files.writeString(accessFile, "{not json");
        Files.setLastModifiedTime(accessFile, FileTime.from(Instant.now().plusSeconds(5)));
        assertThat(call(filter, "GET", "/api/me", token("admin@example.com")).response().getStatus()).isEqualTo(403);

        Files.delete(accessFile);
        assertThat(call(filter, "GET", "/api/me", token("admin@example.com")).response().getStatus()).isEqualTo(403);
    }

    @Test
    void untilTheSwitchAdmitsExactlyTheParticipantsOfTheAccessFileWithoutAnyReadingOfThePolicy() throws Exception {
        Files.delete(new DataLayout(directory.resolve("data")).participants());
        Files.writeString(accessFile,
                "{\"admins\": [\"admin@example.com\"], \"participants\": [\"Ben@example.com\", \"admin@example.com\"]}");
        Files.setLastModifiedTime(accessFile, FileTime.from(Instant.now().plusSeconds(5)));

        Outcome ben = call(filter, "GET", "/api/me", token("ben@example.com"));
        assertThat(ben.passed()).isTrue();
        assertThat(ben.user()).isEqualTo(new CurrentUser("ben@example.com", false));
        assertThat(call(filter, "GET", "/api/me", token("admin@example.com")).user())
                .isEqualTo(new CurrentUser("admin@example.com", true));
        assertThat(call(filter, "GET", "/api/me", token("carl@example.com")).response().getStatus()).isEqualTo(403);

        // The switch removes the list: from then on only the monitor's reading counts, and there is none.
        Files.writeString(accessFile, "{\"admins\": [\"admin@example.com\"]}");
        Files.setLastModifiedTime(accessFile, FileTime.from(Instant.now().plusSeconds(10)));
        assertThat(call(filter, "GET", "/api/me", token("ben@example.com")).response().getStatus()).isEqualTo(503);
    }

    @Test
    void untilTheSwitchIgnoresTheMonitorsReading() throws Exception {
        Files.writeString(accessFile, "{\"admins\": [\"admin@example.com\"], \"participants\": []}");
        Files.setLastModifiedTime(accessFile, FileTime.from(Instant.now().plusSeconds(5)));

        assertThat(call(filter, "GET", "/api/me", token("anna@example.com")).response().getStatus()).isEqualTo(403);
    }

    @Test
    void letsOnlyTheHealthCheckThroughWithoutToken() throws Exception {
        assertThat(call(filter, "GET", "/actuator/health", null).passed()).isTrue();
        assertThat(call(filter, "POST", "/actuator/health", null).passed()).isFalse();
        assertThat(call(filter, "GET", "/actuator/health/x", null).passed()).isFalse();
        assertThat(call(filter, "GET", "/actuator", null).passed()).isFalse();
    }
}
