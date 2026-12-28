package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** What the web server itself does with an answer, so this needs a real one. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CompressionTest {

    private static final String SCRIPT = "export const text = 'the same words again and again';\n".repeat(200);

    @TempDir
    private static Path directory;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) throws IOException {
        Path frontend = Files.createDirectories(directory.resolve("frontend"));
        Files.writeString(frontend.resolve("chunk.js"), SCRIPT);
        registry.add("portal.data-directory", () -> directory.resolve("data").toString());
        registry.add("portal.secrets-directory", () -> directory.resolve("secrets").toString());
        registry.add("spring.web.resources.static-locations", () -> frontend.toUri().toString());
    }

    @Test
    @DisplayName("the files of the page and large JSON answers are compressed, and hold the same as before")
    void compressed() throws IOException, InterruptedException {
        HttpResponse<byte[]> script = get("/chunk.js", "gzip");
        HttpResponse<byte[]> examples = get("/api/examples", "gzip");

        assertThat(script.headers().firstValue("Content-Encoding")).contains("gzip");
        assertThat(script.body().length).isLessThan(SCRIPT.length() / 3);
        assertThat(unzipped(script)).isEqualTo(SCRIPT.getBytes());
        assertThat(examples.headers().firstValue("Content-Encoding")).contains("gzip");
        assertThat(JsonMappers.standard().readTree(unzipped(examples)))
                .isEqualTo(JsonMappers.standard().readTree(get("/api/examples", "identity").body()));
    }

    @Test
    @DisplayName("who does not ask for it, and small answers such as the health check, get plain text")
    void plain() throws IOException, InterruptedException {
        HttpResponse<byte[]> script = get("/chunk.js", "identity");

        assertThat(script.headers().firstValue("Content-Encoding")).isEmpty();
        assertThat(script.body()).isEqualTo(SCRIPT.getBytes());
        assertThat(get("/actuator/health", "gzip").headers().firstValue("Content-Encoding")).isEmpty();
    }

    private HttpResponse<byte[]> get(String path, String encoding) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept-Encoding", encoding).build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            assertThat(response.statusCode()).as(path).isEqualTo(200);
            return response;
        }
    }

    private static byte[] unzipped(HttpResponse<byte[]> response) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(response.body()))) {
            return in.readAllBytes();
        }
    }
}
