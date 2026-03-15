package com.camal.terminalpromptmoderator.service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

final class GeminiExecution {

    private final UUID executionId;
    private final Path workingDirectory;
    private final String model;
    private final String prompt;
    private final Instant createdAt;
    private final int maxOutputBytes;
    private final ByteArrayOutputStream outputBuffer;
    private GeminiExecutionStatus status;
    private Instant startedAt;
    private Instant finishedAt;
    private Instant lastUpdatedAt;
    private Instant lastAccessedAt;
    private boolean timedOut;
    private boolean truncated;
    private Integer exitCode;
    private String errorCode;
    private String errorMessage;
    private Process process;

    GeminiExecution(UUID executionId, Path workingDirectory, String prompt, String model, int maxOutputBytes, Instant createdAt) {
        this.executionId = executionId;
        this.workingDirectory = workingDirectory;
        this.model = model;
        this.prompt = prompt;
        this.createdAt = createdAt;
        this.maxOutputBytes = maxOutputBytes;
        this.outputBuffer = new ByteArrayOutputStream();
        this.status = GeminiExecutionStatus.QUEUED;
        this.lastUpdatedAt = createdAt;
        this.lastAccessedAt = createdAt;
    }

    UUID executionId() {
        return executionId;
    }

    synchronized void markRunning(Process process, Instant startedAt) {
        this.process = process;
        this.startedAt = startedAt;
        this.lastUpdatedAt = startedAt;
        this.status = GeminiExecutionStatus.RUNNING;
    }

    synchronized void appendOutput(byte[] buffer, int bytesRead, Instant updatedAt) {
        int remainingCapacity = maxOutputBytes - outputBuffer.size();
        if (remainingCapacity > 0) {
            int bytesToWrite = Math.min(bytesRead, remainingCapacity);
            outputBuffer.write(buffer, 0, bytesToWrite);
            if (bytesToWrite < bytesRead) {
                truncated = true;
            }
        } else {
            truncated = true;
        }
        lastUpdatedAt = updatedAt;
    }

    synchronized void markSucceeded(int exitCode, Instant finishedAt) {
        if (status != GeminiExecutionStatus.RUNNING) {
            return;
        }
        process = null;
        status = GeminiExecutionStatus.SUCCEEDED;
        this.exitCode = exitCode;
        this.finishedAt = finishedAt;
        lastUpdatedAt = finishedAt;
    }

    synchronized void markFailed(String errorCode, String errorMessage, Integer exitCode, Instant finishedAt) {
        if (status != GeminiExecutionStatus.RUNNING && status != GeminiExecutionStatus.QUEUED) {
            return;
        }
        process = null;
        status = GeminiExecutionStatus.FAILED;
        this.exitCode = exitCode;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.finishedAt = finishedAt;
        lastUpdatedAt = finishedAt;
    }

    synchronized boolean markTimedOut(String errorCode, String errorMessage, Instant finishedAt) {
        if (status != GeminiExecutionStatus.RUNNING) {
            return false;
        }
        process = null;
        status = GeminiExecutionStatus.TIMED_OUT;
        timedOut = true;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.finishedAt = finishedAt;
        lastUpdatedAt = finishedAt;
        return true;
    }

    synchronized void recordExitCode(int exitCode, Instant updatedAt) {
        this.exitCode = exitCode;
        lastUpdatedAt = updatedAt;
    }

    synchronized boolean isTimedOut() {
        return status == GeminiExecutionStatus.TIMED_OUT;
    }

    synchronized boolean isExpired(Duration idleTimeout, Instant now) {
        if (status == GeminiExecutionStatus.QUEUED || status == GeminiExecutionStatus.RUNNING) {
            return false;
        }
        Instant expirationAnchor = lastUpdatedAt.isAfter(lastAccessedAt) ? lastUpdatedAt : lastAccessedAt;
        return expirationAnchor.plus(idleTimeout).isBefore(now);
    }

    synchronized void touch(Instant touchedAt) {
        lastAccessedAt = touchedAt;
    }

    synchronized GeminiExecutionSnapshot snapshot() {
        return new GeminiExecutionSnapshot(
                executionId.toString(),
                workingDirectory.toString(),
                model,
                prompt,
                status.name(),
                createdAt,
                startedAt,
                finishedAt,
                lastUpdatedAt,
                outputBuffer.toString(StandardCharsets.UTF_8),
                timedOut,
                truncated,
                exitCode,
                errorCode,
                errorMessage
        );
    }
}
