package com.mabj.transcriptiontool.client;

import com.mabj.transcriptiontool.config.OpenRouterProperties;
import com.mabj.transcriptiontool.dto.TranscriptAnalysis;
import com.mabj.transcriptiontool.dto.llm.LLMMessage;
import com.mabj.transcriptiontool.dto.llm.LLMRequest;
import com.mabj.transcriptiontool.dto.llm.LLMResponse;
import com.mabj.transcriptiontool.dto.llm.ProviderPreferences;
import com.mabj.transcriptiontool.dto.llm.ResponseFormat;
import com.mabj.transcriptiontool.exception.UpstreamException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Objects;

@Slf4j
@Component
public class ProtocolWriterClient {

    private static final String SERVICE = "LLM";

    private final WebClient webClient;
    private final OpenRouterProperties.ProtocolWriter cfg;
    private final PromptRepository prompts;
    private final JsonMapper jsonMapper;

    public ProtocolWriterClient(WebClient openRouterWebClient, OpenRouterProperties props,
                                PromptRepository prompts, JsonMapper jsonMapper) {
        this.webClient = openRouterWebClient;
        this.cfg = props.protocolWriter();
        this.prompts = prompts;
        this.jsonMapper = jsonMapper;
    }

    /** Råtranskript → strukturerat protokoll enligt JSON-schemat. */
    public Mono<TranscriptAnalysis> write(String rawTranscript) {
        LLMRequest request = new LLMRequest(
                cfg.model(),
                cfg.temperature(),
                List.of(LLMMessage.system(prompts.systemPrompt()), LLMMessage.user(rawTranscript)),
                ResponseFormat.strictJsonSchema(cfg.schemaName(), prompts.analysisSchema()),
                new ProviderPreferences(true));            // bara providers som stöder response_format

        return Mono.defer(() -> webClient.post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(request)
                        .retrieve()
                        .onStatus(HttpStatusCode::isError, UpstreamErrors.toException(SERVICE))
                        .bodyToMono(LLMResponse.class))
                .timeout(cfg.timeout())
                .retryWhen(UpstreamErrors.retrySpec(cfg.maxRetries()))
                .onErrorMap(e -> UpstreamErrors.mapTransportErrors(SERVICE, cfg.timeout(), e))
                .map(this::toAnalysis);
    }

    TranscriptAnalysis toAnalysis(LLMResponse response) {
        if (response.choices() == null || response.choices().isEmpty()) {
            throw new UpstreamException(SERVICE, null, "Svaret saknar choices.");
        }
        LLMResponse.Choice choice = response.choices().getFirst();
        if ("length".equals(choice.finishReason())) {
            throw new UpstreamException(SERVICE, null,
                    "Svaret trunkerades (finish_reason=length). Välj en modell med större output-gräns.");
        }
        String content = choice.message() == null ? null : choice.message().content();
        if (!StringUtils.hasText(content)) {
            throw new UpstreamException(SERVICE, null, "Tomt svar från modellen.");
        }
        if (response.usage() != null) {
            log.debug("LLM {}: {} in / {} ut tokens, kostnad ${}", response.model(),
                    response.usage().promptTokens(), response.usage().completionTokens(), response.usage().cost());
        }
        try {
            TranscriptAnalysis a = jsonMapper.readValue(stripCodeFence(content), TranscriptAnalysis.class);
            return new TranscriptAnalysis(
                    Objects.requireNonNullElse(a.correctedText(), ""),
                    Objects.requireNonNullElse(a.summary(), List.of()),
                    Objects.requireNonNullElse(a.actionItems(), List.of()));
        } catch (JacksonException e) {
            throw new UpstreamException(SERVICE, null, "Ogiltig JSON från modellen: " + e.getOriginalMessage());
        }
    }

    /** Skydd mot modeller som ändå svarar med ```json … ```. */
    static String stripCodeFence(String s) {
        String t = s.strip();
        if (!t.startsWith("```")) return t;
        int firstNewline = t.indexOf('\n');
        int lastFence = t.lastIndexOf("```");
        return (firstNewline > 0 && lastFence > firstNewline) ? t.substring(firstNewline + 1, lastFence).strip() : t;
    }
}
