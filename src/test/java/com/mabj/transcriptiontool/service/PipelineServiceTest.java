package com.mabj.transcriptiontool.service;

import com.mabj.transcriptiontool.client.ProtocolWriterClient;
import com.mabj.transcriptiontool.client.TranscriberClient;
import com.mabj.transcriptiontool.dto.TranscriptAnalysis;
import com.mabj.transcriptiontool.exception.TranscriptionException;
import com.mabj.transcriptiontool.exception.UpstreamException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.codec.multipart.FilePart;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PipelineServiceTest {

    private static final Path SRC = Path.of("job", "input.mp3");
    private static final Path SEG0 = Path.of("job", "seg_000.ogg");
    private static final Path SEG1 = Path.of("job", "seg_001.ogg");
    private static final TranscriptAnalysis RESULT = new TranscriptAnalysis("rätt", List.of(), List.of());

    @Mock TempFileService tempFiles;
    @Mock AudioPreprocessor preprocessor;
    @Mock TranscriberClient transcriber;
    @Mock ProtocolWriterClient protocolWriter;
    @Mock FilePart file;

    @InjectMocks PipelineService pipeline;

    @BeforeEach
    void setUp() {
        when(tempFiles.save(file)).thenReturn(Mono.just(SRC));
        when(preprocessor.normalize(SRC)).thenReturn(Mono.just(List.of(SEG0, SEG1)));
    }

    @Test
    void keepsSegmentOrderAndDeletesJob() {
        when(transcriber.transcribe(SEG0)).thenReturn(Mono.just("ett").delayElement(Duration.ofMillis(200)));
        when(transcriber.transcribe(SEG1)).thenReturn(Mono.just("två"));
        when(protocolWriter.write("ett\ntvå")).thenReturn(Mono.just(RESULT));

        StepVerifier.create(pipeline.process(file))
                .expectNext(RESULT)
                .expectComplete()
                .verify(Duration.ofSeconds(5));

        verify(tempFiles, timeout(1000)).deleteJob(SRC);   // doFinally körs efter terminalsignalen
    }

    @Test
    void deletesJobOnError() {
        when(transcriber.transcribe(SEG0)).thenReturn(Mono.error(new UpstreamException("STT", 500, "fel")));

        StepVerifier.create(pipeline.process(file))
                .expectError(UpstreamException.class)
                .verify(Duration.ofSeconds(5));

        verify(tempFiles, timeout(1000)).deleteJob(SRC);   // doFinally körs efter terminalsignalen
    }

    @Test
    void deletesJobOnCancel() {
        when(transcriber.transcribe(SEG0)).thenReturn(Mono.never());

        StepVerifier.create(pipeline.process(file))
                .thenAwait(Duration.ofMillis(100))
                .thenCancel()
                .verify(Duration.ofSeconds(5));

        verify(tempFiles, timeout(1000)).deleteJob(SRC);   // doFinally körs efter terminalsignalen
    }

    @Test
    void emptyTranscriptionFailsWithoutCallingProtocolWriter() {
        when(transcriber.transcribe(any())).thenReturn(Mono.just(""));

        StepVerifier.create(pipeline.process(file))
                .expectError(TranscriptionException.class)
                .verify(Duration.ofSeconds(5));

        verifyNoInteractions(protocolWriter);
        verify(tempFiles, timeout(1000)).deleteJob(SRC);   // doFinally körs efter terminalsignalen
    }
}
