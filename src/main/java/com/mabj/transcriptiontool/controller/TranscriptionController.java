package com.mabj.transcriptiontool.controller;

import com.mabj.transcriptiontool.dto.TranscriptAnalysis;
import com.mabj.transcriptiontool.service.PipelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TranscriptionController {

    private final PipelineService pipelineService;

    @PostMapping(value = "/pipeline",
                 consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
                 produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<TranscriptAnalysis> pipeline(@RequestPart("file") FilePart file) {
        return pipelineService.process(file);
    }
}
