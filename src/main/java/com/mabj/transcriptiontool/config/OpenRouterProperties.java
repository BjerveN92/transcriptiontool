package com.mabj.transcriptiontool.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties("openrouter")
public record OpenRouterProperties(
        @NotBlank String baseUrl,
        @NotBlank String apiKey,                 // saknas nyckel → appen startar inte
        @NotNull @Valid Transcriber transcriber,
        @NotNull @Valid ProtocolWriter protocolWriter
) {
    /** Steg 1: ASR/STT. */
    public record Transcriber(
            @NotBlank String model,
            String language,                     // tom = auto-detect
            @NotNull Duration timeout,
            @PositiveOrZero int maxRetries
    ) {}

    /** Steg 2: LLM-protokollföraren. */
    public record ProtocolWriter(
            @NotBlank String model,
            @DecimalMin("0.0") @DecimalMax("2.0") double temperature,
            @NotNull Resource systemPrompt,
            @NotNull Resource schema,
            @NotBlank String schemaName,
            @NotNull Duration timeout,
            @PositiveOrZero int maxRetries
    ) {}
}
