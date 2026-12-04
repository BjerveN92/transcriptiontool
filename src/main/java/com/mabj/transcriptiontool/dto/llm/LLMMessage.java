package com.mabj.transcriptiontool.dto.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** "role" är OpenRouters fältnamn: system = instruktion, user = indata. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LLMMessage(String role, String content) {
    public static LLMMessage system(String content) {
        return new LLMMessage("system", content);
    }

    public static LLMMessage user(String content) {
        return new LLMMessage("user", content);
    }
}
