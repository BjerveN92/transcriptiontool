package com.mabj.transcriptiontool.client;

import com.mabj.transcriptiontool.exception.UpstreamException;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/** Gemensam felhantering och retry för OpenRouter-anrop. */
final class UpstreamErrors {

    private UpstreamErrors() {}

    static Function<ClientResponse, Mono<? extends Throwable>> toException(String service) {
        return response -> response.bodyToMono(String.class)
                .defaultIfEmpty("")
                .map(body -> new UpstreamException(service, response.statusCode().value(), truncate(body, 500)));
    }

    /** Backoff 1 s, 2 s … bara för 429/5xx. Timeout och 4xx görs inte om. */
    static Retry retrySpec(int maxRetries) {
        return Retry.backoff(maxRetries, Duration.ofSeconds(1))
                .filter(e -> e instanceof UpstreamException u && u.isRetryable())
                .onRetryExhaustedThrow((spec, signal) -> signal.failure());
    }

    static Throwable mapTransportErrors(String service, Duration timeout, Throwable e) {
        return switch (e) {
            case TimeoutException t -> new UpstreamException(service, null, "Timeout efter " + timeout.toSeconds() + " s");
            case WebClientRequestException r -> new UpstreamException(service, null, "Nätverksfel: " + r.getMessage());
            default -> e;
        };
    }

    static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
