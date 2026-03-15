package com.camal.terminalpromptmoderator.api.dto;

import java.time.Instant;

public record GeminiExecutionStatusResponse(
        boolean success,
        String executionId,
        String status,
        String workingDirectory,
        String model,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt,
        Instant lastUpdatedAt,
        String output,
        boolean timedOut,
        boolean truncated,
        Integer exitCode,
        String errorCode,
        String errorMessage
) {
}
