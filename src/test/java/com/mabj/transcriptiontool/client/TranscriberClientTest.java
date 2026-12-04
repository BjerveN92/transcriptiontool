package com.mabj.transcriptiontool.client;

import com.mabj.transcriptiontool.config.OpenRouterProperties;
import com.mabj.transcriptiontool.exception.UpstreamException;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.junit5.StartStop;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class TranscriberClientTest {

    @StartStop
    final MockWebServer server = new MockWebServer();

    @TempDir
    Path tempDir;

    Path segment;

    @BeforeEach
    void createSegment() throws IOException {
        segment = Files.write(tempDir.resolve("seg_000.ogg"), new byte[]{1, 2, 3});
    }

    private TranscriberClient client(String language) {
        var props = new OpenRouterProperties(server.url("/").toString(), "test-key",
                new OpenRouterProperties.Transcriber("test/stt-model", language, Duration.ofSeconds(5), 2),
                null);
        WebClient webClient = WebClient.builder()
                .baseUrl(props.baseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey())
                .build();
        return new TranscriberClient(webClient, props);
    }

    private static MockResponse ok(String text) {
        return new MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body("{\"text\":\"" + text + "\",\"usage\":{\"seconds\":1.0,\"cost\":0.0001},\"extra\":true}")
                .build();
    }

    private static MockResponse status(int code) {
        return new MockResponse.Builder().code(code).body("fel").build();
    }

    @Test
    void sendsMultipartWithAuthorizationAndReturnsStrippedText() throws InterruptedException {
        server.enqueue(ok("  hej  "));

        StepVerifier.create(client("").transcribe(segment))
                .expectNext("hej")
                .verifyComplete();

        RecordedRequest request = server.takeRequest();
        assertThat(request.getTarget()).isEqualTo("/audio/transcriptions");
        assertThat(request.getHeaders().get("Authorization")).isEqualTo("Bearer test-key");
        String body = request.getBody().utf8();
        assertThat(body)
                .contains("name=\"model\"")
                .contains("filename=\"seg_000.ogg\"")
                .doesNotContain("name=\"language\"");
    }

    @Test
    void sendsLanguageWhenConfigured() throws InterruptedException {
        server.enqueue(ok("hej"));

        StepVerifier.create(client("sv").transcribe(segment))
                .expectNext("hej")
                .verifyComplete();

        assertThat(server.takeRequest().getBody().utf8()).contains("name=\"language\"");
    }

    @Test
    void retriesAfter429() {
        server.enqueue(status(429));
        server.enqueue(ok("hej"));

        StepVerifier.create(client("").transcribe(segment))
                .expectNext("hej")
                .expectComplete()
                .verify(Duration.ofSeconds(15));

        assertThat(server.getRequestCount()).isEqualTo(2);
    }

    @Test
    void givesUpAfterRepeated500() {
        server.enqueue(status(500));
        server.enqueue(status(500));
        server.enqueue(status(500));

        StepVerifier.create(client("").transcribe(segment))
                .expectErrorSatisfies(e -> assertThat(e)
                        .isInstanceOf(UpstreamException.class)
                        .hasMessageContaining("500"))
                .verify(Duration.ofSeconds(15));

        assertThat(server.getRequestCount()).isEqualTo(3);
    }

    @Test
    void doesNotRetry400() {
        server.enqueue(status(400));

        StepVerifier.create(client("").transcribe(segment))
                .expectError(UpstreamException.class)
                .verify(Duration.ofSeconds(15));

        assertThat(server.getRequestCount()).isEqualTo(1);
    }
}
