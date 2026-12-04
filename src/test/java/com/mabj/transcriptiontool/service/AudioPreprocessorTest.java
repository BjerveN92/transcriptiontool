package com.mabj.transcriptiontool.service;

import com.mabj.transcriptiontool.config.FfmpegProperties;
import com.mabj.transcriptiontool.exception.TranscriptionException;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.test.StepVerifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AudioPreprocessorTest {

    @TempDir
    Path jobDir;

    @BeforeAll
    static void requireFfmpeg() {
        Assumptions.assumeTrue(ffmpegExists(), "ffmpeg saknas i PATH");
    }

    private static boolean ffmpegExists() {
        try {
            return run("ffmpeg", "-version") == 0;
        } catch (IOException e) {
            return false;
        }
    }

    private static int run(String... cmd) throws IOException {
        Process p = new ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            return p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private AudioPreprocessor preprocessor(Duration segmentLength) {
        return new AudioPreprocessor(new FfmpegProperties("ffmpeg", 16000, "24k", segmentLength,
                Duration.ofMinutes(1), jobDir));
    }

    private Path sine() throws IOException {
        Path input = jobDir.resolve("input.wav");
        assertThat(run("ffmpeg", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=10", input.toString()))
                .isZero();
        return input;
    }

    @Test
    void shortFileGivesOneSegment() throws IOException {
        StepVerifier.create(preprocessor(Duration.ofMinutes(10)).normalize(sine()))
                .assertNext(segments -> assertThat(segments)
                        .extracting(p -> p.getFileName().toString())
                        .containsExactly("seg_000.ogg"))
                .expectComplete()
                .verify(Duration.ofSeconds(60));
    }

    @Test
    void longFileGivesSegmentsInOrder() throws IOException {
        StepVerifier.create(preprocessor(Duration.ofSeconds(4)).normalize(sine()))
                .assertNext(segments -> assertThat(segments)
                        .extracting(p -> p.getFileName().toString())
                        .containsExactly("seg_000.ogg", "seg_001.ogg", "seg_002.ogg"))
                .expectComplete()
                .verify(Duration.ofSeconds(60));
    }

    @Test
    void brokenFileGivesTranscriptionException() throws IOException {
        Path broken = Files.writeString(jobDir.resolve("input.mp3"), "inte ljud");

        StepVerifier.create(preprocessor(Duration.ofMinutes(10)).normalize(broken))
                .expectError(TranscriptionException.class)
                .verify(Duration.ofSeconds(60));
    }
}
