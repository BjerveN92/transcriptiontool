package com.mabj.transcriptiontool.service;

import com.mabj.transcriptiontool.config.FfmpegProperties;
import com.mabj.transcriptiontool.exception.TranscriptionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class TempFileService {

    static final List<String> ALLOWED = List.of("mp3", "wav", "m4a", "ogg", "opus", "flac", "webm");

    private final FfmpegProperties props;

    /** Streamar uppladdningen till <tempDir>/<uuid>/input.<ext>. Filnamnet används bara för filändelsen. */
    public Mono<Path> save(FilePart file) {
        String ext = extensionOf(file.filename());
        if (!ALLOWED.contains(ext)) {
            return Mono.error(new TranscriptionException("Filtypen stöds inte: ." + ext + " (tillåtna: " + ALLOWED + ")"));
        }
        return Mono.fromCallable(() -> Files.createDirectories(root().resolve(UUID.randomUUID().toString())))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(jobDir -> {
                    Path target = jobDir.resolve("input." + ext);
                    return file.transferTo(target)
                            .then(Mono.fromCallable(() -> requireNonEmpty(target))
                                    .subscribeOn(Schedulers.boundedElastic()))
                            .onErrorResume(e -> {
                                deleteJob(target);
                                return Mono.error(e);
                            });
                });
    }

    /** Raderar hela jobbkatalogen (asynkront, blockerar inte Netty-tråden). */
    public void deleteJob(Path fileInJob) {
        Path jobDir = fileInJob.getParent();
        Schedulers.boundedElastic().schedule(() -> deleteRecursively(jobDir));
    }

    /** Rensar rester från krascher eller låsta filer (Windows) vid start. */
    @EventListener(ApplicationReadyEvent.class)
    public void cleanOrphans() {
        if (!Files.isDirectory(root())) return;
        try (Stream<Path> children = Files.list(root())) {
            children.forEach(this::deleteRecursively);
        } catch (IOException e) {
            log.warn("Kunde inte rensa {}: {}", root(), e.getMessage());
        }
    }

    static String extensionOf(String filename) {
        int dot = filename == null ? -1 : filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private Path root() {
        return props.tempDir().toAbsolutePath().normalize();
    }

    private Path requireNonEmpty(Path p) throws IOException {
        if (Files.size(p) == 0) throw new TranscriptionException("Filen är tom.");
        return p;
    }

    private void deleteRecursively(Path dir) {
        if (dir == null) return;
        Path abs = dir.toAbsolutePath().normalize();
        if (!abs.startsWith(root()) || abs.equals(root()) || !Files.exists(abs)) return;   // radera aldrig utanför tempDir
        try (Stream<Path> walk = Files.walk(abs)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("Kunde inte radera {}: {}", p, e.getMessage());
                }
            });
        } catch (IOException e) {
            log.warn("Kunde inte radera {}: {}", abs, e.getMessage());
        }
    }
}
