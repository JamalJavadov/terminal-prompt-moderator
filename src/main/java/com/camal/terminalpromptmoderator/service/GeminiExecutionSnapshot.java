package com.camal.terminalpromptmoderator.service;

import java.time.Instant;

record GeminiExecutionSnapshot(
        String executionId,
        String workingDirectory,
        String model,
        String prompt,
        String status,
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
