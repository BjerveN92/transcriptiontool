package com.mabj.transcriptiontool.exception;

import lombok.Getter;

/** 502: OpenRouter svarade med fel, timeout eller ogiltig JSON. */
@Getter
public class UpstreamException extends RuntimeException {

    private final String service;     // "STT" | "LLM"
    private final Integer status;     // null = inget HTTP-svar

    public UpstreamException(String service, Integer status, String detail) {
        super(service + (status != null ? " svarade " + status : " fel") + ": " + detail);
        this.service = service;
        this.status = status;
    }

    public boolean isRetryable() {
        return status != null && (status == 429 || status >= 500);
    }
}
