package com.kronos.benchmark.worker.launcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.worker.monitoring.FakeGoogle;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** The launcher as a browser behind Identity-Aware Proxy sees it: over HTTP, with signed tokens and a stand-in for Google. */
class LauncherTest {

    private static final String AUDIENCE = "/projects/979/locations/asia-southeast1/services/kronos-launcher";
    private static final String MACHINE = "/compute/v1/projects/kronos-1/zones/asia-southeast1-c/instances/kronos-vm";
    private static final String BACKEND = "/compute/v1/projects/kronos-1/global/backendServices/kronos-portal";
    private static final String POLICY = "/v1/projects/979/iap_web/compute/services/1947:getIamPolicy";
    private static final String MIA = "mia@corp.example";
    private static final String WAKE_UP = "Wake Up</button>";

    private static ECKey iapKey;

    private final FakeGoogle google = new FakeGoogle();
    private final HttpClient browser = HttpClient.newHttpClient();
    private volatile Instant now = Instant.parse("2026-12-25T09:00:00Z");
    private Launcher launcher;

    @BeforeAll
    static void key() throws JOSEException {
        iapKey = new ECKeyGenerator(Curve.P_256).keyID("google-1").generate();
    }

    @BeforeEach
    void setUp() {
        google.iapKeys = new JWKSet(iapKey.toPublicJWK()).toString();
        google.changePolicy(policy -> {
            ArrayNode bindings = policy.putArray("bindings");
            bindings.addObject().put("role", "roles/iap.httpsResourceAccessor").putArray("members")
                    .add("user:Mia@corp.example").add("user:ben@corp.example").add("group:team@corp.example")
                    .add("domain:corp.example");
            bindings.addObject().put("role", "roles/iap.httpsResourceAccessor").putArray("members")
                    .add("user:temp@corp.example");
            ((ObjectNode) bindings.get(1)).putObject("condition").put("title", "until-friday");
            bindings.addObject().put("role", "roles/iap.admin").putArray("members").add("user:boss@corp.example");
        });
        launcher = Launcher.start(settings(), () -> now);
    }

    @AfterEach
    void tearDown() {
        launcher.close();
        google.close();
    }

    private Map<String, String> settings() {
        return new HashMap<>(Map.of("PORT", "0", "KRONOS_GOOGLE_STAND_IN", google.addresses().compute(),
                "KRONOS_IAP_AUDIENCE", AUDIENCE, "KRONOS_LAUNCHER_VM", MACHINE.substring("/compute/v1/".length()),
                "KRONOS_LAUNCHER_GROUP", "projects/kronos-1/zones/asia-southeast1-c/instanceGroups/kronos-ig",
                "KRONOS_LAUNCHER_BACKEND", BACKEND.substring("/compute/v1/".length()),
                "KRONOS_IAP_RESOURCE", "projects/979/iap_web/compute/services/1947",
                "KRONOS_PORTAL_URL", "https://kronos.example"));
    }

    private static String token(String person, String audience, ECKey key, Instant ends) throws JOSEException {
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("google-1").build(),
                new JWTClaimsSet.Builder().issuer("https://cloud.google.com/iap").audience(audience).subject("1")
                        .claim("email", person).issueTime(Date.from(ends.minusSeconds(600)))
                        .expirationTime(Date.from(ends)).build());
        token.sign(new ECDSASigner(key));
        return token.serialize();
    }

    private static String token(String person) {
        try {
            return token(person, AUDIENCE, iapKey, Instant.now().plusSeconds(300));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpRequest.Builder request(String path, String token) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + launcher.port() + path));
        return token == null ? request : request.header("x-goog-iap-jwt-assertion", token);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> open() throws IOException, InterruptedException {
        return send(request("/", token(MIA)));
    }

    private HttpRequest.Builder button(String person) {
        return request("/start", token(person)).header("Sec-Fetch-Site", "same-origin")
                .POST(HttpRequest.BodyPublishers.noBody());
    }

    private HttpResponse<String> press(String person) throws IOException, InterruptedException {
        return send(button(person));
    }

    /** @param started how long ago Google started the VM */
    private void machine(String status, Duration started, String labels) {
        google.machine = "{\"status\":\"" + status + "\",\"labels\":{" + labels + "},\"lastStartTimestamp\":\""
                + now.minus(started).atOffset(ZoneOffset.ofHours(-8)) + "\"}";
        // The next page asks Google again instead of sharing the last reading.
        now = now.plus(KronosMachine.SHARED);
    }

    @Test
    void letsNobodyInWithoutATokenOfIapForTheLauncherItself() throws Exception {
        Instant valid = Instant.now().plusSeconds(300);
        ECKey other = new ECKeyGenerator(Curve.P_256).keyID("google-1").generate();
        String[] refused = {null, "", "not-a-token", token(MIA, AUDIENCE, other, valid),
            token(MIA, AUDIENCE, iapKey, Instant.now().minusSeconds(60)),
            token(MIA, "/projects/979/global/backendServices/1947", iapKey, valid)};

        for (String token : refused) {
            for (HttpRequest.Builder request : List.of(request("/", token), request("/start", token)
                    .header("Sec-Fetch-Site", "same-origin").POST(HttpRequest.BodyPublishers.noBody()))) {
                HttpResponse<String> answer = send(request);
                assertThat(answer.statusCode()).as("token %s", token).isEqualTo(401);
                assertThat(answer.body()).contains("You are not signed in").doesNotContain(WAKE_UP);
            }
        }
        assertThat(google.asked).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            TERMINATED   | HEALTHY   | 0 |                               | Kronos is off                 | 0
            TERMINATED   | UNHEALTHY | 0 | "kronos-maintenance":"true"   | Kronos is off for maintenance | 30
            PROVISIONING | UNHEALTHY | 0 |                               | Kronos is starting            | 4
            STAGING      | UNHEALTHY | 0 |                               | Kronos is starting            | 4
            RUNNING      | UNHEALTHY | 4 | "app":"kronos"                | Kronos is starting            | 4
            RUNNING      | UNHEALTHY | 5 | "app":"kronos"                | Kronos is on                  | 4
            RUNNING      | UNHEALTHY | 1 | "kronos-maintenance":"true"   | Kronos is off for maintenance | 30
            RUNNING      | HEALTHY   | 1 | "app":"kronos"                | Kronos is on                  | 0
            RUNNING      | HEALTHY   | 9 | "kronos-maintenance":"true"   | Kronos is on                  | 0
            PENDING_STOP | HEALTHY   | 9 |                               | Kronos is stopping            | 4
            STOPPING     | HEALTHY   | 9 |                               | Kronos is stopping            | 4
            REPAIRING    | UNHEALTHY | 9 |                               | Kronos does not answer        | 30
            SUSPENDED    | UNHEALTHY | 9 |                               | Nothing is known about Kronos | 30
            """)
    void saysWhatKronosDoesAndOffersOnlyWhatIsPossible(String status, String health, int minutes, String labels,
            String title, int again) throws Exception {
        google.health = health;
        machine(status, Duration.ofMinutes(minutes), labels == null ? "" : labels);

        HttpResponse<String> page = open();

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("<title>" + title + "</title>", "<h1>" + title + "</h1>", MIA);
        assertThat(page.body().contains(WAKE_UP)).isEqualTo(title.equals("Kronos is off"));
        boolean on = title.equals("Kronos is on") && health.equals("HEALTHY");
        assertThat(page.body().contains("Open Kronos")).isEqualTo(on);
        assertThat(page.body().contains("/admin/stop")).isEqualTo(on);
        assertThat(page.body()).contains("<body data-again=\"" + again + "\">");
        assertThat(page.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(page.headers().firstValue("Content-Security-Policy").orElseThrow())
                .contains("default-src 'none'", "frame-ancestors 'none'");
    }

    @Test
    void theBrowserMayRunOnlyTheScriptOfThePage() throws Exception {
        HttpResponse<String> page = open();

        String[] scripts = page.body().split("<script>");
        assertThat(scripts).hasSize(2);
        String fingerprint = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                .digest(scripts[1].substring(0, scripts[1].indexOf("</script>")).getBytes(StandardCharsets.UTF_8)));
        assertThat(page.headers().firstValue("Content-Security-Policy").orElseThrow())
                .contains("; script-src 'sha256-" + fingerprint + "';");
    }

    /** The portal closes first, and the VM stops about 20 seconds later. A stop soon after a start is no new start. */
    @ParameterizedTest
    @ValueSource(ints = {2, 300})
    void followsAStopWithoutAlarmAndSaysOnlyWhatGoogleHasConfirmed(int minutes) throws Exception {
        Duration started = Duration.ofMinutes(minutes);
        Instant start = now.minus(started);
        google.health = "HEALTHY";
        machine("RUNNING", started, "");
        assertThat(open().body()).contains("<h1>Kronos is on</h1>", "Open Kronos");

        google.health = "UNHEALTHY";
        machine("RUNNING", Duration.between(start, now), "");
        assertThat(open().body()).contains("<h1>Kronos is on</h1>", "Kronos does not answer right now")
                .doesNotContain("Open Kronos", "tell a Kronos administrator", "Kronos is stopping");
        machine("STOPPING", Duration.between(start, now), "");
        assertThat(open().body()).contains("<h1>Kronos is stopping</h1>").doesNotContain(WAKE_UP);
        machine("TERMINATED", Duration.between(start, now), "");
        assertThat(open().body()).contains("<h1>Kronos is off</h1>", WAKE_UP);
    }

    @Test
    void warnsWhenThePortalIsSilentForLongUntilItAnswersAgain() throws Exception {
        machine("RUNNING", Duration.ofHours(1), "");
        assertThat(open().body()).contains("Kronos does not answer right now");

        now = now.plus(KronosMachine.LONGEST_SILENCE);
        assertThat(open().body()).contains("<h1>Kronos does not answer</h1>", "tell a Kronos administrator");

        google.health = "HEALTHY";
        now = now.plus(KronosMachine.SHARED);
        assertThat(open().body()).contains("Open Kronos");
        google.health = "UNHEALTHY";
        now = now.plus(KronosMachine.SHARED);
        assertThat(open().body()).contains("Kronos does not answer right now");
    }

    @Test
    void aStartThatIsFollowedAndTakesTooLongIsAProblemAtOnce() throws Exception {
        machine("RUNNING", Duration.ofMinutes(1), "");
        assertThat(open().body()).contains("… Kronos is starting");

        now = now.plus(KronosMachine.LONGEST_START);
        assertThat(open().body()).contains("<h1>Kronos does not answer</h1>");
    }

    @Test
    void aPersonWithAccessStartsKronosAndFollowsItUntilItIsOn() throws Exception {
        assertThat(open().body()).contains("Applications, settings and reports are kept", WAKE_UP);

        HttpResponse<String> pressed = press(MIA);

        assertThat(pressed.statusCode()).isEqualTo(303);
        assertThat(pressed.headers().firstValue("Location")).contains("/");
        assertThat(google.starts).containsExactly("Kronos started by " + MIA);
        // Google still says that the VM is off, and nobody is invited to press again.
        now = now.plusSeconds(8);
        assertThat(open().body()).contains("… The machine is starting", "0:08 of about 2 minutes").doesNotContain(WAKE_UP);

        machine("STAGING", Duration.ofDays(2), "");
        assertThat(open().body()).contains("… The machine is starting");
        machine("RUNNING", Duration.ofSeconds(63), "");
        assertThat(open().body()).contains("✓ The machine is on", "… Kronos is starting", "1:05 of about 2 minutes");
        google.health = "HEALTHY";
        machine("RUNNING", Duration.ofMinutes(192), "");
        assertThat(open().body()).contains("On for 3 h 12 min.", "href=\"https://kronos.example/\">Open Kronos",
                "href=\"https://kronos.example/admin/stop\" target=\"_blank\" rel=\"noopener\">Stop", "administrators only");

        // Nothing else is ever asked, above all nothing that stops the VM.
        assertThat(google.asked.stream().map(address -> address.replaceAll("requestId=.*", "")).distinct())
                .containsExactlyInAnyOrder(POLICY, MACHINE, MACHINE + "/start?", BACKEND + "/getHealth");
    }

    @Test
    void manyPeopleAtOnceMakeOneStartAndManyPagesOneQuestion() {
        List<CompletableFuture<Integer>> answers = Stream.of(MIA, "ben@corp.example", MIA, "ben@corp.example", MIA, MIA)
                .map(person -> browser.sendAsync(button(person).build(), HttpResponse.BodyHandlers.discarding())
                        .thenApply(HttpResponse::statusCode)).toList();

        assertThat(answers).extracting(CompletableFuture::join).containsOnly(303);
        assertThat(google.starts).hasSize(1);

        google.asked.clear();
        Stream.generate(() -> request("/", token(MIA)).build()).limit(6)
                .map(request -> browser.sendAsync(request, HttpResponse.BodyHandlers.discarding())).toList()
                .forEach(CompletableFuture::join);
        assertThat(google.asked).containsExactly(MACHINE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"nobody@corp.example", "temp@corp.example", "boss@corp.example", "team@corp.example"})
    void nobodyWithoutAccessToKronosStartsIt(String person) throws Exception {
        HttpResponse<String> pressed = press(person);

        assertThat(pressed.statusCode()).isEqualTo(403);
        assertThat(pressed.body()).contains("you have no access to Kronos", person);
        assertThat(google.starts).isEmpty();
    }

    @Test
    void readsTheListOfPeopleAtEveryStart() throws Exception {
        google.changePolicy(policy -> policy.putArray("bindings"));

        assertThat(press(MIA).statusCode()).isEqualTo(403);

        google.answerFirst("getIamPolicy", 403, "{}", 1);
        assertThat(press(MIA).body()).contains("Google Cloud did not say who has access");
        google.answerFirst("getIamPolicy", 503, "{}", 3);
        assertThat(press(MIA).statusCode()).isEqualTo(503);
        assertThat(google.starts).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"RUNNING,HEALTHY,", "RUNNING,UNHEALTHY,", "STAGING,UNHEALTHY,", "STOPPING,UNHEALTHY,", "PENDING_STOP,HEALTHY,",
        "REPAIRING,UNHEALTHY,", "SUSPENDED,UNHEALTHY,", "TERMINATED,UNHEALTHY,kronos-maintenance"})
    void startsOnlyAMachineThatIsOffAndNotInMaintenance(String status, String health, String label) throws Exception {
        google.health = health;
        machine(status, Duration.ofHours(1), label == null ? "" : "\"" + label + "\":\"true\"");

        assertThat(press(MIA).statusCode()).isIn(303, 503);

        assertThat(google.starts).isEmpty();
    }

    @Test
    void startsNothingWhenTheStateCannotBeRead() throws Exception {
        google.answerFirst("/instances/", 403, "{}", 2);

        HttpResponse<String> pressed = press(MIA);

        assertThat(pressed.statusCode()).isEqualTo(503);
        assertThat(pressed.body()).contains("Nothing is known about Kronos").doesNotContain(WAKE_UP);
        assertThat(google.starts).isEmpty();
    }

    @Test
    void openingAPageOrAnotherWebsiteNeverStartsAnything() throws Exception {
        open();
        HttpResponse<String> afterSignIn = send(request("/start", token(MIA)).header("Sec-Fetch-Site", "same-origin"));
        assertThat(afterSignIn.statusCode()).isEqualTo(303);
        assertThat(afterSignIn.headers().firstValue("Location")).contains("/");

        for (String from : new String[] {null, "cross-site", "same-site", "none"}) {
            HttpRequest.Builder foreign = request("/start", token(MIA)).POST(HttpRequest.BodyPublishers.noBody());
            HttpResponse<String> answer = send(from == null ? foreign : foreign.header("Sec-Fetch-Site", from));
            assertThat(answer.statusCode()).as("from %s", from).isEqualTo(403);
            assertThat(answer.body()).contains("did not come from this page");
        }
        assertThat(send(request("/", token(MIA)).POST(HttpRequest.BodyPublishers.noBody())).statusCode()).isEqualTo(404);
        assertThat(google.starts).isEmpty();
    }

    @Test
    void saysWhenAStartDidNotWorkAndLetsPeopleTryAgain() throws Exception {
        google.answerFirst("/start", 400, "{\"error\":{\"message\":\"quota\"}}", 1);
        HttpResponse<String> refused = press(MIA);
        assertThat(refused.statusCode()).isEqualTo(503);
        assertThat(refused.body()).contains("Google Cloud did not confirm the start", WAKE_UP).doesNotContain("quota");

        press(MIA);
        now = now.plus(KronosMachine.SEEN_LATE);
        assertThat(open().body()).contains("The last start did not work", WAKE_UP);

        press("ben@corp.example");
        assertThat(google.starts).hasSize(2);
        now = now.plus(KronosMachine.LONGEST_START);
        assertThat(open().body()).contains(WAKE_UP).doesNotContain("did not work");
    }

    @Test
    void aMachineThatWasStoppedSoonAfterItsStartIsSimplyOff() throws Exception {
        press(MIA);
        machine("RUNNING", Duration.ofSeconds(90), "");
        open();
        machine("TERMINATED", Duration.ofSeconds(100), "");

        assertThat(open().body()).contains(WAKE_UP).doesNotContain("did not work");
    }

    @Test
    void refusesToRunWithoutCompleteSettings() {
        for (String name : List.of("KRONOS_IAP_AUDIENCE", "KRONOS_LAUNCHER_VM", "KRONOS_LAUNCHER_GROUP",
                "KRONOS_LAUNCHER_BACKEND", "KRONOS_IAP_RESOURCE", "KRONOS_PORTAL_URL")) {
            for (String value : List.of("", "https://elsewhere.example/", "projects/a/../b", "http://kronos.example")) {
                Map<String, String> wrong = settings();
                wrong.put(name, value);
                assertThatThrownBy(() -> Launcher.start(wrong)).isInstanceOf(KronosException.class).hasMessageContaining(name);
            }
        }
    }
}
