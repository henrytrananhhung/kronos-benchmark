package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.config.PortalProperties;
import jakarta.servlet.Filter;
import java.io.IOException;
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

/** The demo with one click. Its key comes from a secret file and never leaves the portal. */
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
            portal = MockMvcTester.from(context, builder -> builder.addFilters(filter).build());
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
            return directory().resolve("secrets").resolve("demo.json");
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

            assertThat(send(HttpMethod.POST, "/api/demo", null).status()).isEqualTo(404);
            assertThat(send(HttpMethod.GET, "/api/applications", null).json()).isEmpty();
            assertThat(keyFile()).doesNotExist();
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
