package com.camal.terminalpromptmoderator.api.dto;

public record GeminiExecutionCreateResponse(
        boolean success,
        String executionId,
        String status,
        String workingDirectory,
        String error
) {
}
