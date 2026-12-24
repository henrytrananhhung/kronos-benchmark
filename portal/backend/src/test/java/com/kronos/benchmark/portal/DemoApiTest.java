package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.demo.model.DemoMode;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The demos with one click. Their key comes from a secret file and never leaves the portal. */
class DemoApiTest {

    private static final String KEY = "demo-secret-management-key";

    private record Answer(int status, String text) {

        JsonNode json() {
            return JsonMappers.standard().readTree(text);
        }
    }

    abstract static class WithPortal {

        MockMvcTester portal;

        abstract Path directory();

        @BeforeEach
        void start(@Autowired WebApplicationContext context) throws IOException {
            for (String name : List.of("data", "secrets")) {
                Path folder = directory().resolve(name);
                if (Files.exists(folder)) {
                    try (Stream<Path> files = Files.walk(folder)) {
                        for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                            Files.delete(file);
                        }
                    }
                }
            }
            Filter filter = context.getBean("localRequestFilter", Filter.class);
            Filter identity = context.getBean("identityFilter", Filter.class);
            portal = MockMvcTester.from(context, builder -> builder.addFilters(filter, identity).build());
        }

        Answer send(HttpMethod method, String path, Object body) {
            MockMvcTester.MockMvcRequestBuilder request = portal.method(method).uri(path);
            if (body != null) {
                request.contentType(MediaType.APPLICATION_JSON)
                        .content(JsonMappers.standard().writeValueAsString(body));
            }
            MvcTestResult result = request.exchange();
            try {
                return new Answer(result.getResponse().getStatus(), result.getResponse().getContentAsString());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        Path keyFile() {
            return keyFile("demo");
        }

        Path keyFile(String id) {
            return directory().resolve("secrets").resolve(id + ".json");
        }
    }

    @Nested
    @SpringBootTest
    class SwitchedOff extends WithPortal {

        @TempDir
        static Path directory;

        @DynamicPropertySource
        static void folders(DynamicPropertyRegistry registry) {
            registry.add("portal.data-directory", () -> directory.resolve("data").toString());
            registry.add("portal.secrets-directory", () -> directory.resolve("secrets").toString());
            // The key is there, but the demo is off by default.
            registry.add("portal.demo.key", () -> KEY);
        }

        @Override
        Path directory() {
            return directory;
        }

        @Test
        void isOffByDefaultAndCreatesNothing() {
            assertThat(send(HttpMethod.GET, "/api/demo", null).json().path("available").asBoolean()).isFalse();

            for (DemoMode mode : DemoMode.values()) {
                assertThat(send(HttpMethod.POST, "/api/demo?mode=" + mode, null).status()).isEqualTo(404);
                assertThat(keyFile(mode.id())).doesNotExist();
            }
            assertThat(send(HttpMethod.GET, "/api/applications", null).json()).isEmpty();
        }
    }

    @Nested
    @SpringBootTest
    class SwitchedOn extends WithPortal {

        @TempDir
        static Path directory;

        @DynamicPropertySource
        static void folders(DynamicPropertyRegistry registry) {
            registry.add("portal.data-directory", () -> directory.resolve("data").toString());
            registry.add("portal.secrets-directory", () -> directory.resolve("secrets").toString());
            registry.add("portal.demo.enabled", () -> "true");
            registry.add("portal.demo.key", () -> KEY);
        }

        @Override
        Path directory() {
            return directory;
        }

        @Test
        void neverShowsTheKeyInItsSettings(@Autowired PortalProperties properties) {
            assertThat(properties.toString()).doesNotContain(KEY).contains("key=***");
        }

        @Test
        void createsTheDemoWithItsKeyForTheMockOnly() {
            assertThat(send(HttpMethod.GET, "/api/demo", null).text()).doesNotContain(KEY);

            Answer created = send(HttpMethod.POST, "/api/demo", null);

            assertThat(created.status()).isEqualTo(200);
            assertThat(created.text()).doesNotContain(KEY);
            assertThat(created.json().at("/summary/id").asString()).isEqualTo("demo");
            assertThat(created.json().at("/summary/baseUrl").asString()).isEqualTo("http://mock:8080");
            assertThat(created.json().at("/summary/keySaved").asBoolean()).isTrue();
            assertThat(created.json().at("/summary/valid").asBoolean()).isTrue();
            assertThat(JsonFiles.read(keyFile(), StoredKey.class)).isEqualTo(new StoredKey("http://mock:8080", KEY));
            assertThat(send(HttpMethod.GET, "/api/applications", null).text()).doesNotContain(KEY);
            assertThat(send(HttpMethod.GET, "/api/runs", null).json()).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({
            "SYNCHRONOUS, demo, standard-seed, http://mock:8080",
            "ASYNCHRONOUS, demo-async, mock-async, http://mock-async:8080",
            "HYBRID, demo-hybrid, mock-hybrid, http://mock-hybrid:8080"})
        void everyModeIsItsPublishedExampleReadyToRun(String mode, String id, String example, String address) {
            Answer created = send(HttpMethod.POST, "/api/demo?mode=" + mode, null);

            assertThat(created.status()).isEqualTo(200);
            assertThat(created.json().at("/summary/id").asString()).isEqualTo(id);
            assertThat(created.json().at("/summary/valid").asBoolean()).isTrue();
            assertThat(created.json().at("/summary/keySaved").asBoolean()).isTrue();
            assertThat(created.json().at("/summary/issues")).isEmpty();
            // Requests, response cases and IDs are those of the example. Only the ID and the name differ.
            ObjectNode published = published(example);
            ObjectNode configuration = (ObjectNode) JsonMappers.standard()
                    .readTree(created.json().path("configuration").asString());
            assertThat(configuration.at("/application/baseUrl").asString()).isEqualTo(address);
            published.remove("application");
            configuration.remove("application");
            assertThat(configuration).isEqualTo(published);
            assertThat(JsonFiles.read(keyFile(id), StoredKey.class)).isEqualTo(new StoredKey(address, KEY));
            assertThat(send(HttpMethod.GET, "/api/runs", null).json()).isEmpty();
        }

        @Test
        void acceptedRequestsHaveTheirCaseAndTheirId() {
            JsonNode asynchronous = operations("ASYNCHRONOUS");
            JsonNode hybrid = operations("HYBRID");

            for (JsonNode accepting : List.of(asynchronous.path("reserve"), asynchronous.path("deposit"),
                    hybrid.path("reserve"))) {
                assertThat(accepting.at("/outcomes/0/as").asString()).isEqualTo("PENDING");
                assertThat(accepting.has("correlation")).isTrue();
            }
            assertThat(hybrid.at("/deposit/outcomes/0/as").asString()).isEqualTo("SUCCESS");
        }

        @Test
        void saysHowToStartAMockThatIsNotRunningByItself() throws IOException {
            JsonNode modes = send(HttpMethod.GET, "/api/demo", null).json().path("modes");

            assertThat(modes).extracting(mode -> mode.path("mode").asString())
                    .containsExactly("SYNCHRONOUS", "ASYNCHRONOUS", "HYBRID");
            assertThat(modes.get(0).path("startCommand").isNull()).isTrue();
            String compose = Files.readString(Path.of("../../compose.yaml"));
            for (JsonNode mode : List.of(modes.get(1), modes.get(2))) {
                String command = mode.path("startCommand").asString();
                assertThat(command).startsWith("docker compose --profile async up -d --wait ");
                String service = command.substring(command.lastIndexOf(' ') + 1);
                assertThat(compose).contains("\n  " + service + ":\n    <<: *mock\n    profiles: [async]\n");
            }
        }

        @Test
        void neverShowsTheKeyOfAnyMode() {
            for (DemoMode mode : DemoMode.values()) {
                assertThat(send(HttpMethod.POST, "/api/demo?mode=" + mode, null).text()).doesNotContain(KEY);
            }
            for (String path : List.of("/api/demo", "/api/applications", "/api/applications/demo",
                    "/api/applications/demo-async", "/api/applications/demo-hybrid", "/api/examples")) {
                assertThat(send(HttpMethod.GET, path, null).text()).as(path).doesNotContain(KEY);
            }
        }

        @Test
        void refusesAModeThatDoesNotExist() {
            assertThat(send(HttpMethod.POST, "/api/demo?mode=OTHER", null).status()).isEqualTo(400);
            assertThat(send(HttpMethod.GET, "/api/applications", null).json()).isEmpty();
        }

        private JsonNode operations(String mode) {
            return JsonMappers.standard().readTree(send(HttpMethod.POST, "/api/demo?mode=" + mode, null)
                    .json().path("configuration").asString()).path("operations");
        }

        private static ObjectNode published(String example) {
            try (InputStream stream = DemoApiTest.class.getResourceAsStream("/kronos/examples/" + example + ".json")) {
                return (ObjectNode) JsonMappers.standard().readTree(stream);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Test
        void neverReplacesADemoThatWasChanged() throws IOException {
            String configuration = send(HttpMethod.POST, "/api/demo", null).json().path("configuration").asString();
            String changed = configuration.replace("http://mock:8080", "http://elsewhere:9000");
            assertThat(send(HttpMethod.PUT, "/api/applications/demo", Map.of("configuration", changed)).status())
                    .isEqualTo(200);
            byte[] key = Files.readAllBytes(keyFile());

            Answer again = send(HttpMethod.POST, "/api/demo", null);

            assertThat(again.json().path("configuration").asString()).isEqualTo(changed);
            // The key stays bound to the mock, so it is not used for the other address.
            assertThat(again.json().at("/summary/keySaved").asBoolean()).isFalse();
            assertThat(Files.readAllBytes(keyFile())).isEqualTo(key);
        }

        @Test
        void neverReplacesAKeyThatIsStoredForTheId() throws IOException {
            Files.createDirectories(keyFile().getParent());
            JsonFiles.writePrivate(keyFile(), new StoredKey("http://mock:8080", "another-key"));

            Answer refused = send(HttpMethod.POST, "/api/demo", null);

            assertThat(refused.status()).isEqualTo(409);
            assertThat(JsonFiles.read(keyFile(), StoredKey.class).isFor("http://mock:8080")).isTrue();
            assertThat(Files.readString(keyFile())).contains("another-key");
            assertThat(send(HttpMethod.GET, "/api/applications", null).json()).isEmpty();
        }
    }
}
