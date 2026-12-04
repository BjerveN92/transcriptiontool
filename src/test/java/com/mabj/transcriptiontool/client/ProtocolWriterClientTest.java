package com.mabj.transcriptiontool.client;

import com.mabj.transcriptiontool.config.OpenRouterProperties;
import com.mabj.transcriptiontool.dto.TranscriptAnalysis;
import com.mabj.transcriptiontool.exception.UpstreamException;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.junit5.StartStop;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProtocolWriterClientTest {

    private static final String ANALYSIS =
            "{\"correctedText\":\"Hej\",\"summary\":[\"En punkt\"],\"actionItems\":[]}";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @StartStop
    final MockWebServer server = new MockWebServer();

    private ProtocolWriterClient client() throws IOException {
        var props = new OpenRouterProperties(server.url("/").toString(), "test-key", null,
                new OpenRouterProperties.ProtocolWriter("test/llm-model", 0.2,
                        new ClassPathResource("prompts/system-prompt.txt"),
                        new ClassPathResource("schema/transcript-analysis.schema.json"),
                        "transcript_analysis", Duration.ofSeconds(5), 1));
        WebClient webClient = WebClient.builder().baseUrl(props.baseUrl()).build();
        return new ProtocolWriterClient(webClient, props, new PromptRepository(props, jsonMapper), jsonMapper);
    }

    private MockResponse completion(String content, String finishReason) {
        String body = jsonMapper.writeValueAsString(Map.of(
                "model", "test/llm-model",
                "choices", List.of(Map.of(
                        "message", Map.of("role", "assistant", "content", content),
                        "finish_reason", finishReason))));
        return new MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(body)
                .build();
    }

    @Test
    void sendsStrictSchemaAndParsesContent() throws Exception {
        server.enqueue(completion(ANALYSIS, "stop"));

        StepVerifier.create(client().write("råtext"))
                .expectNext(new TranscriptAnalysis("Hej", List.of("En punkt"), List.of()))
                .verifyComplete();

        RecordedRequest request = server.takeRequest();
        assertThat(request.getTarget()).isEqualTo("/chat/completions");
        assertThat(request.getBody().utf8())
                .contains("\"response_format\"")
                .contains("\"strict\":true")
                .contains("\"require_parameters\":true")
                .contains("\"additionalProperties\":false");
    }

    @Test
    void parsesContentInCodeFence() throws Exception {
        server.enqueue(completion("```json\n" + ANALYSIS + "\n```", "stop"));

        StepVerifier.create(client().write("råtext"))
                .assertNext(a -> assertThat(a.correctedText()).isEqualTo("Hej"))
                .verifyComplete();
    }

    @Test
    void invalidJsonGivesUpstreamException() throws Exception {
        server.enqueue(completion("inte json", "stop"));

        StepVerifier.create(client().write("råtext"))
                .expectError(UpstreamException.class)
                .verify(Duration.ofSeconds(10));
    }

    @Test
    void truncatedAnswerGivesUpstreamException() throws Exception {
        server.enqueue(completion(ANALYSIS, "length"));

        StepVerifier.create(client().write("råtext"))
                .expectErrorSatisfies(e -> assertThat(e)
                        .isInstanceOf(UpstreamException.class)
                        .hasMessageContaining("finish_reason=length"))
                .verify(Duration.ofSeconds(10));
    }
}
