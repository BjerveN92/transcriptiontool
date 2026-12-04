package com.mabj.transcriptiontool.dto.stt;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record TranscriptionResponse(String text, Usage usage) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(Double seconds, Double cost) {}
}
