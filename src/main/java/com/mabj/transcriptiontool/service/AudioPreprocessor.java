package com.mabj.transcriptiontool.service;

import com.mabj.transcriptiontool.config.FfmpegProperties;
import com.mabj.transcriptiontool.exception.TranscriptionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class AudioPreprocessor {

    private static final Pattern SEGMENT = Pattern.compile("seg_\\d{3}\\.ogg");

    private final FfmpegProperties props;

    /**
     * Transkodar till mono · 16 kHz · Opus och segmenterar i samma ffmpeg-körning.
     * Korta filer ger ett segment, så flödet är alltid detsamma.
     */
    public Mono<List<Path>> normalize(Path src) {
        Path jobDir = src.getParent();
        List<String> cmd = command(src, jobDir);
        AtomicReference<Process> process = new AtomicReference<>();

        return Mono.fromCallable(() -> run(cmd, process))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnCancel(() -> kill(process))             // före timeout: timeout avbryter uppströms → kill
                .timeout(props.timeout())
                .onErrorMap(TimeoutException.class,
                        e -> new TranscriptionException("ffmpeg tog längre än " + props.timeout().toMinutes() + " min."))
                .then(Mono.fromCallable(() -> listSegments(jobDir)).subscribeOn(Schedulers.boundedElastic()));
    }

    List<String> command(Path src, Path jobDir) {
        return List.of(
                props.path(), "-hide_banner", "-nostdin", "-y",
                "-i", src.toString(),
                "-vn",                                        // webm kan innehålla video
                "-ac", "1",
                "-ar", String.valueOf(props.sampleRate()),
                "-c:a", "libopus", "-b:a", props.bitrate(), "-application", "voip",
                "-f", "segment",
                "-segment_time", String.valueOf(props.segmentLength().toSeconds()),
                "-segment_format", "ogg",
                "-reset_timestamps", "1",
                jobDir.resolve("seg_%03d.ogg").toString());
    }

    private int run(List<String> cmd, AtomicReference<Process> ref) throws IOException, InterruptedException {
        log.debug("ffmpeg: {}", String.join(" ", cmd));
        Process p;
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new IllegalStateException("Kunde inte starta ffmpeg (" + props.path() + "). Sätt FFMPEG_PATH.", e);
        }
        ref.set(p);
        String output;
        try (InputStream in = p.getInputStream()) {
            output = new String(in.readAllBytes(), StandardCharsets.UTF_8);   // dränera, annars kan ffmpeg blockera
        }
        int exit = p.waitFor();
        if (exit != 0) {
            throw new TranscriptionException("ffmpeg kunde inte läsa ljudfilen (exit " + exit + "): " + tail(output, 400));
        }
        return exit;
    }

    private List<Path> listSegments(Path jobDir) throws IOException {
        try (Stream<Path> files = Files.list(jobDir)) {
            List<Path> segments = files
                    .filter(p -> SEGMENT.matcher(p.getFileName().toString()).matches())
                    .sorted()
                    .toList();
            if (segments.isEmpty()) throw new TranscriptionException("Inget ljud hittades i filen.");
            return segments;
        }
    }

    private static void kill(AtomicReference<Process> ref) {
        Process p = ref.get();
        if (p != null && p.isAlive()) p.destroyForcibly();
    }

    private static String tail(String s, int max) {
        String t = s.strip();
        return t.length() <= max ? t : "…" + t.substring(t.length() - max);
    }
}
