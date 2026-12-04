package com.mabj.transcriptiontool.dto.llm;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LLMRequest(
        String model,
        double temperature,
        List<LLMMessage> messages,
        @JsonProperty("response_format") ResponseFormat responseFormat,
        ProviderPreferences provider
) {}
