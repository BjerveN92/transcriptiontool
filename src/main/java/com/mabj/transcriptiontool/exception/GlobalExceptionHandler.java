package com.mabj.transcriptiontool.exception;

import com.mabj.transcriptiontool.dto.ErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ServerWebInputException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(TranscriptionException.class)
    ResponseEntity<ErrorResponse> badRequest(TranscriptionException e) {
        return build(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(UpstreamException.class)
    ResponseEntity<ErrorResponse> upstream(UpstreamException e) {
        log.warn(e.getMessage());
        return build(HttpStatus.BAD_GATEWAY, e.getMessage());
    }

    @ExceptionHandler(DataBufferLimitException.class)
    ResponseEntity<ErrorResponse> tooLarge(DataBufferLimitException e) {
        return build(HttpStatus.CONTENT_TOO_LARGE, "Filen är för stor (max 200 MB).");
    }

    /** Multipart-fel, t.ex. saknad del "file" eller överskriden diskgräns (wrappad). */
    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ErrorResponse> input(ServerWebInputException e) {
        if (NestedExceptionUtils.getMostSpecificCause(e) instanceof DataBufferLimitException) {
            return build(HttpStatus.CONTENT_TOO_LARGE, "Filen är för stor (max 200 MB).");
        }
        return build(HttpStatus.BAD_REQUEST, e.getReason());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        log.error("Oväntat fel", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());   // lokal app: visa orsaken
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message));
    }
}
