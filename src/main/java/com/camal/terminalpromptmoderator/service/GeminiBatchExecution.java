package com.camal.terminalpromptmoderator.service;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class GeminiBatchExecution {

    private final UUID batchId;
    private final Path workingDirectory;
    private final List<GeminiBatchItemExecution> itemExecutions;
    private GeminiBatchStatus overallStatus;
    private Instant lastUpdatedAt;

    GeminiBatchExecution(
            UUID batchId,
            Path workingDirectory,
            List<GeminiBatchItemExecution> itemExecutions,
            Instant createdAt
    ) {
        this.batchId = batchId;
        this.workingDirectory = workingDirectory;
        this.itemExecutions = itemExecutions;
        this.overallStatus = GeminiBatchStatus.QUEUED;
        this.lastUpdatedAt = createdAt;
    }

    synchronized void markRunning(Instant updatedAt) {
        overallStatus = GeminiBatchStatus.RUNNING;
        lastUpdatedAt = updatedAt;
    }

    synchronized void markItemRunning(int order, Instant updatedAt) {
        findRequiredItem(order).markRunning();
        lastUpdatedAt = updatedAt;
    }

    synchronized void markItemSucceeded(int order, String output, Integer exitCode, boolean truncated, Instant updatedAt) {
        findRequiredItem(order).markSucceeded(output, exitCode, truncated);
        lastUpdatedAt = updatedAt;
    }

    synchronized void markItemFailed(
            int order,
            String output,
            Integer exitCode,
            boolean truncated,
            String errorCode,
            String errorMessage,
            Instant updatedAt
    ) {
        findRequiredItem(order).markFailed(output, exitCode, truncated, errorCode, errorMessage);
        lastUpdatedAt = updatedAt;
    }

    synchronized void markItemTimedOut(
            int order,
            String output,
            boolean truncated,
            String errorCode,
            String errorMessage,
            Instant updatedAt
    ) {
        findRequiredItem(order).markTimedOut(output, truncated, errorCode, errorMessage);
        lastUpdatedAt = updatedAt;
    }

    synchronized void markRemainingSkippedAfter(int order, Instant updatedAt) {
        boolean skipRemaining = false;
        for (GeminiBatchItemExecution itemExecution : itemExecutions) {
            if (skipRemaining) {
                itemExecution.markSkipped();
            }
            if (itemExecution.order() == order) {
                skipRemaining = true;
            }
        }
        lastUpdatedAt = updatedAt;
    }

    synchronized void markSucceeded(Instant updatedAt) {
        overallStatus = GeminiBatchStatus.SUCCEEDED;
        lastUpdatedAt = updatedAt;
    }

    synchronized void markFailed(Instant updatedAt) {
        overallStatus = GeminiBatchStatus.FAILED;
        lastUpdatedAt = updatedAt;
    }

    synchronized void markTimedOut(Instant updatedAt) {
        overallStatus = GeminiBatchStatus.TIMED_OUT;
        lastUpdatedAt = updatedAt;
    }

    synchronized void touch(Instant touchedAt) {
        lastUpdatedAt = touchedAt;
    }

    synchronized boolean isExpired(Duration idleTimeout, Instant now) {
        if (overallStatus == GeminiBatchStatus.QUEUED || overallStatus == GeminiBatchStatus.RUNNING) {
            return false;
        }
        return lastUpdatedAt.plus(idleTimeout).isBefore(now);
    }

    synchronized GeminiBatchExecutionSnapshot snapshot() {
        return new GeminiBatchExecutionSnapshot(
                batchId.toString(),
                overallStatus.name(),
                workingDirectory.toString(),
                itemExecutions.stream()
                        .map(GeminiBatchItemExecution::snapshot)
                        .toList()
        );
    }

    private GeminiBatchItemExecution findRequiredItem(int order) {
        return itemExecutions.stream()
                .filter(itemExecution -> itemExecution.order() == order)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Batch item was not found."));
    }
}
