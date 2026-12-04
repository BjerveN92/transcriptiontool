package com.mabj.transcriptiontool.service;

import com.mabj.transcriptiontool.client.ProtocolWriterClient;
import com.mabj.transcriptiontool.client.TranscriberClient;
import com.mabj.transcriptiontool.dto.TranscriptAnalysis;
import com.mabj.transcriptiontool.exception.TranscriptionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineService {

    private final TempFileService tempFiles;
    private final AudioPreprocessor preprocessor;
    private final TranscriberClient transcriber;
    private final ProtocolWriterClient protocolWriter;

    public Mono<TranscriptAnalysis> process(FilePart file) {
        return tempFiles.save(file)
                .flatMap(src -> preprocessor.normalize(src)
                        .doOnNext(segments -> log.info("{} segment att transkribera", segments.size()))
                        .flatMapMany(Flux::fromIterable)
                        .concatMap(transcriber::transcribe)          // ett i taget, ordningen bevaras
                        .filter(StringUtils::hasText)
                        .collect(Collectors.joining("\n"))
                        .filter(StringUtils::hasText)
                        .switchIfEmpty(Mono.error(() -> new TranscriptionException("Inget tal kunde transkriberas.")))
                        .doOnNext(raw -> log.debug("Råtranskript: {} tecken", raw.length()))
                        .flatMap(protocolWriter::write)
                        .doFinally(signal -> {                       // ON_COMPLETE, ON_ERROR, CANCEL
                            log.debug("Pipeline avslutad: {}", signal);
                            tempFiles.deleteJob(src);
                        }));
    }
}
