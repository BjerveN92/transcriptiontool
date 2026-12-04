package com.mabj.transcriptiontool.dto.llm;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ProviderPreferences(@JsonProperty("require_parameters") boolean requireParameters) {}
