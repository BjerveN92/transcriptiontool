package com.mabj.transcriptiontool.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;
import java.time.Duration;

@Validated
@ConfigurationProperties("ffmpeg")
public record FfmpegProperties(
        @NotBlank String path,
        @Positive int sampleRate,
        @NotBlank String bitrate,
        @NotNull Duration segmentLength,
        @NotNull Duration timeout,
        @NotNull Path tempDir
) {}
