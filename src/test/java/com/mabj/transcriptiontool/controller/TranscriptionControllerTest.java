package com.mabj.transcriptiontool.controller;

import com.mabj.transcriptiontool.config.CorsProperties;
import com.mabj.transcriptiontool.controller.TranscriptionController;
import com.mabj.transcriptiontool.dto.TranscriptAnalysis;
import com.mabj.transcriptiontool.exception.GlobalExceptionHandler;
import com.mabj.transcriptiontool.exception.TranscriptionException;
import com.mabj.transcriptiontool.exception.UpstreamException;
import com.mabj.transcriptiontool.service.PipelineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@WebFluxTest(TranscriptionController.class)
@Import(GlobalExceptionHandler.class)
@EnableConfigurationProperties(CorsProperties.class) // CorsConfig ingår i slicen
class TranscriptionControllerTest {

        @Autowired
        WebTestClient client;

        @MockitoBean
        PipelineService pipelineService;

        private WebTestClient.ResponseSpec post(String partName) {
                MultipartBodyBuilder body = new MultipartBodyBuilder();
                body.part(partName, new ByteArrayResource(new byte[] { 1, 2, 3 })).filename("mote.mp3");
                return client.post().uri("/api/pipeline")
                                .contentType(MediaType.MULTIPART_FORM_DATA)
                                .bodyValue(body.build())
                                .exchange();
        }

        @Test
        void returnsAnalysisAsJson() {
                when(pipelineService.process(any()))
                                .thenReturn(Mono.just(new TranscriptAnalysis("Hej", List.of("a"), List.of("b"))));

                post("file").expectStatus().isOk()
                                .expectBody()
                                .jsonPath("$.correctedText").isEqualTo("Hej")
                                .jsonPath("$.summary[0]").isEqualTo("a")
                                .jsonPath("$.actionItems[0]").isEqualTo("b");
        }

        @Test
        void upstreamErrorGives502() {
                when(pipelineService.process(any()))
                                .thenReturn(Mono.error(new UpstreamException("LLM", 401, "ogiltig nyckel")));

                post("file").expectStatus().isEqualTo(502)
                                .expectBody()
                                .jsonPath("$.status").isEqualTo(502)
                                .jsonPath("$.error").isEqualTo("Bad Gateway")
                                .jsonPath("$.message").isEqualTo("LLM svarade 401: ogiltig nyckel")
                                .jsonPath("$.timestamp").exists();
        }

        @Test
        void transcriptionErrorGives400() {
                when(pipelineService.process(any()))
                                .thenReturn(Mono.error(new TranscriptionException("Filen är tom.")));

                post("file").expectStatus().isBadRequest()
                                .expectBody()
                                .jsonPath("$.message").isEqualTo("Filen är tom.");
        }

        @Test
        void missingFilePartGives400() {
                post("annat").expectStatus().isBadRequest();
        }
}
