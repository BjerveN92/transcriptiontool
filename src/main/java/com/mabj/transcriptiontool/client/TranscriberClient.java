package com.mabj.transcriptiontool.client;

import com.mabj.transcriptiontool.config.OpenRouterProperties;
import com.mabj.transcriptiontool.dto.stt.TranscriptionResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.nio.file.Path;

@Slf4j
@Component
public class TranscriberClient {

    private static final String SERVICE = "STT";
    private static final MediaType AUDIO_OGG = MediaType.parseMediaType("audio/ogg");

    private final WebClient webClient;
    private final OpenRouterProperties.Transcriber cfg;

    public TranscriberClient(WebClient openRouterWebClient, OpenRouterProperties props) {
        this.webClient = openRouterWebClient;
        this.cfg = props.transcriber();
        log.info("Transkriberare: model={}, language={}", cfg.model(),
                StringUtils.hasText(cfg.language()) ? cfg.language() : "auto");
    }

    /** Ett segment → råtext. Multipart (max 25 MB/fil hos OpenRouter). Formatet tas från filändelsen .ogg. */
    public Mono<String> transcribe(Path segment) {
        return Mono.defer(() -> webClient.post()
                        .uri("/audio/transcriptions")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .body(BodyInserters.fromMultipartData(multipart(segment)))
                        .retrieve()
                        .onStatus(HttpStatusCode::isError, UpstreamErrors.toException(SERVICE))
                        .bodyToMono(TranscriptionResponse.class))
                .timeout(cfg.timeout())
                .retryWhen(UpstreamErrors.retrySpec(cfg.maxRetries()))
                .onErrorMap(e -> UpstreamErrors.mapTransportErrors(SERVICE, cfg.timeout(), e))
                .doOnNext(r -> logUsage(segment, r))
                .map(r -> r.text() == null ? "" : r.text().strip());
    }

    private MultiValueMap<String, HttpEntity<?>> multipart(Path segment) {
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part("model", cfg.model());
        body.part("file", new SyncFileResource(segment))
                .filename(segment.getFileName().toString())
                .contentType(AUDIO_OGG);
        if (StringUtils.hasText(cfg.language())) {
            body.part("language", cfg.language());
        }
        return body.build();
    }

    /**
     * isFile() = false gör att Spring läser filen synkront. Annars används AsynchronousFileChannel,
     * som på Windows + Java 25 inte klarar Nettys buffertar ("closeable shared sessions not supported").
     */
    private static final class SyncFileResource extends FileSystemResource {
        SyncFileResource(Path path) {
            super(path);
        }

        @Override
        public boolean isFile() {
            return false;
        }
    }

    private void logUsage(Path segment, TranscriptionResponse r) {
        if (r.usage() != null) {
            log.debug("STT {}: {} s ljud, kostnad ${}", segment.getFileName(),
                    r.usage().seconds(), r.usage().cost());
        }
    }
}
