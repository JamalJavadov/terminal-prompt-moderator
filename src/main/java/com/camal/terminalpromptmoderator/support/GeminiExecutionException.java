package com.camal.terminalpromptmoderator.support;

public class GeminiExecutionException extends RuntimeException {

    public GeminiExecutionException(String message) {
        super(message);
    }

    public GeminiExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
