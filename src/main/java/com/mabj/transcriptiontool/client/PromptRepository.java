package com.mabj.transcriptiontool.client;

import com.mabj.transcriptiontool.config.OpenRouterProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@Slf4j
@Component
public class PromptRepository {

    private final String systemPrompt;
    private final JsonNode analysisSchema;

    /** Läser prompt och schema en gång vid start. Fel → appen startar inte. */
    public PromptRepository(OpenRouterProperties props, JsonMapper jsonMapper) throws IOException {
        var cfg = props.protocolWriter();
        this.systemPrompt = cfg.systemPrompt().getContentAsString(StandardCharsets.UTF_8).strip();
        if (systemPrompt.isEmpty()) {
            throw new IllegalStateException("Systemprompten är tom: " + cfg.systemPrompt().getDescription());
        }
        try (InputStream in = cfg.schema().getInputStream()) {
            this.analysisSchema = jsonMapper.readTree(in);
        }
        log.info("Protokollförare: model={}, temperature={}, prompt={} ({} tecken)",
                cfg.model(), cfg.temperature(), cfg.systemPrompt().getDescription(), systemPrompt.length());
    }

    public String systemPrompt() {
        return systemPrompt;
    }

    public JsonNode analysisSchema() {
        return analysisSchema;
    }
}
