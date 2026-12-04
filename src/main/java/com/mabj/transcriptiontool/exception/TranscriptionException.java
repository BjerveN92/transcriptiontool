package com.mabj.transcriptiontool.exception;

/** 400: användarens fil går inte att behandla. */
public class TranscriptionException extends RuntimeException {
    public TranscriptionException(String message) {
        super(message);
    }
}
