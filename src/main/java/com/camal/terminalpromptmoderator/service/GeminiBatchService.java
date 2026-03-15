package com.camal.terminalpromptmoderator.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.camal.terminalpromptmoderator.api.dto.GeminiBatchCreateResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchItemResultResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchPromptItemRequest;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchStatusResponse;
import com.camal.terminalpromptmoderator.service.ProcessCommandExecutor.ProcessExecutionResult;
import com.camal.terminalpromptmoderator.support.GeminiBatchNotFoundException;
import com.camal.terminalpromptmoderator.support.GeminiExecutionException;
import com.camal.terminalpromptmoderator.support.GeminiUnavailableException;
import com.camal.terminalpromptmoderator.support.InvalidGeminiBatchRequestException;
import com.camal.terminalpromptmoderator.support.InvalidWorkingDirectoryException;

@Service
public class GeminiBatchService {

    private static final String CODEX_EXECUTABLE = "codex";
    private static final String CODEX_EXEC_COMMAND = "exec";
    private static final String CODEX_MODEL_FLAG = "--model";
    private static final String CODEX_FULL_AUTO_FLAG = "--full-auto";
    private static final String CODEX_SKIP_GIT_REPO_CHECK_FLAG = "--skip-git-repo-check";
    private static final String GEMINI_EXECUTABLE = "gemini";
    private static final String GEMINI_MODEL_FLAG = "--model";
    private static final String GEMINI_PROMPT_FLAG = "-p";
    private static final String GEMINI_OUTPUT_FORMAT_FLAG = "--output-format";
    private static final String GEMINI_JSON_OUTPUT_FORMAT = "json";
    private static final String GEMINI_YOLO_APPROVAL_MODE_FLAG = "--approval-mode=yolo";
    private static final String EXECUTION_FAILED_ERROR_CODE = "EXECUTION_FAILED";
    private static final String EXECUTION_FAILED_ERROR_MESSAGE = "CLI execution failed.";
    private static final String EXECUTION_TIMED_OUT_ERROR_CODE = "EXECUTION_TIMED_OUT";
    private static final String EXECUTION_TIMED_OUT_ERROR_MESSAGE = "CLI execution timed out.";
    private static final String EXECUTION_UNAVAILABLE_ERROR_CODE = "EXECUTION_UNAVAILABLE";
    private static final String EXECUTION_UNAVAILABLE_ERROR_MESSAGE = "Execution CLI is unavailable.";
    private static final String EXECUTION_START_ERROR_MESSAGE = "Unable to execute CLI.";

    private final ProcessCommandExecutor processCommandExecutor;
    private final TerminalSessionProperties sessionProperties;
    private final GeminiExecutionProperties executionProperties;
    private final ExecutionDefaultsProperties executionDefaultsProperties;
    private final ConcurrentMap<UUID, GeminiBatchExecution> batches;
    private final ExecutorService batchExecutor;

    @Autowired
    public GeminiBatchService(
            ProcessCommandExecutor processCommandExecutor,
            TerminalSessionProperties sessionProperties,
            GeminiExecutionProperties executionProperties,
            ExecutionDefaultsProperties executionDefaultsProperties
    ) {
        this(
                processCommandExecutor,
                sessionProperties,
                executionProperties,
                executionDefaultsProperties,
                new ConcurrentHashMap<>(),
                Executors.newCachedThreadPool()
        );
    }

    GeminiBatchService(
            ProcessCommandExecutor processCommandExecutor,
            TerminalSessionProperties sessionProperties,
            GeminiExecutionProperties executionProperties,
            ExecutionDefaultsProperties executionDefaultsProperties,
            ConcurrentMap<UUID, GeminiBatchExecution> batches,
            ExecutorService batchExecutor
    ) {
        this.processCommandExecutor = processCommandExecutor;
        this.sessionProperties = sessionProperties;
        this.executionProperties = executionProperties;
        this.executionDefaultsProperties = executionDefaultsProperties;
        this.batches = batches;
        this.batchExecutor = batchExecutor;
    }

    public GeminiBatchCreateResponse createBatch(String workingDirectory, List<GeminiBatchPromptItemRequest> prompts) {
        evictExpiredBatches();
        Path normalizedWorkingDirectory = validateWorkingDirectory(workingDirectory);
        List<GeminiBatchItemExecution> itemExecutions = createItemExecutions(prompts);
        UUID batchId = UUID.randomUUID();
        GeminiBatchExecution batchExecution = new GeminiBatchExecution(
                batchId,
                normalizedWorkingDirectory,
                itemExecutions,
                Instant.now()
        );
        batchExecution.markRunning(Instant.now());
        batches.put(batchId, batchExecution);

        try {
            batchExecutor.submit(() -> executeBatch(batchExecution, normalizedWorkingDirectory, itemExecutions));
        } catch (RuntimeException exception) {
            batches.remove(batchId);
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        }

        return new GeminiBatchCreateResponse(
                true,
                batchId.toString(),
                GeminiBatchStatus.RUNNING.name(),
                itemExecutions.size(),
                normalizedWorkingDirectory.toString()
        );
    }

    public GeminiBatchStatusResponse getBatch(String batchId) {
        evictExpiredBatches();
        GeminiBatchExecution batchExecution = getRequiredBatch(batchId);
        batchExecution.touch(Instant.now());
        GeminiBatchExecutionSnapshot snapshot = batchExecution.snapshot();
        return new GeminiBatchStatusResponse(
                true,
                snapshot.batchId(),
                snapshot.overallStatus(),
                snapshot.workingDirectory(),
                snapshot.itemResults().stream()
                        .map(this::toItemResultResponse)
                        .toList()
        );
    }

    @PreDestroy
    void shutdownExecutor() {
        batchExecutor.shutdownNow();
    }

    private void executeBatch(
            GeminiBatchExecution batchExecution,
            Path workingDirectory,
            List<GeminiBatchItemExecution> itemExecutions
    ) {
        for (GeminiBatchItemExecution itemExecution : itemExecutions) {
            Instant startedAt = Instant.now();
            batchExecution.markItemRunning(itemExecution.order(), startedAt);
            try {
                ProcessExecutionResult result = processCommandExecutor.execute(
                        workingDirectory,
                        buildCommand(itemExecution),
                        executionProperties.getTimeout(),
                        executionProperties.getMaxOutputBytes()
                );
                Instant finishedAt = Instant.now();
                if (result.timedOut()) {
                    batchExecution.markItemTimedOut(
                            itemExecution.order(),
                            result.output(),
                            result.truncated(),
                            EXECUTION_TIMED_OUT_ERROR_CODE,
                            EXECUTION_TIMED_OUT_ERROR_MESSAGE,
                            finishedAt
                    );
                    batchExecution.markRemainingSkippedAfter(itemExecution.order(), finishedAt);
                    batchExecution.markTimedOut(finishedAt);
                    return;
                }
                if (result.exitCode() != null && result.exitCode() == 0) {
                    batchExecution.markItemSucceeded(
                            itemExecution.order(),
                            result.output(),
                            result.exitCode(),
                            result.truncated(),
                            finishedAt
                    );
                    continue;
                }
                batchExecution.markItemFailed(
                        itemExecution.order(),
                        result.output(),
                        result.exitCode(),
                        result.truncated(),
                        EXECUTION_FAILED_ERROR_CODE,
                        EXECUTION_FAILED_ERROR_MESSAGE,
                        finishedAt
                );
                batchExecution.markRemainingSkippedAfter(itemExecution.order(), finishedAt);
                batchExecution.markFailed(finishedAt);
                return;
            } catch (GeminiUnavailableException exception) {
                Instant failedAt = Instant.now();
                batchExecution.markItemFailed(
                        itemExecution.order(),
                        "",
                        null,
                        false,
                        EXECUTION_UNAVAILABLE_ERROR_CODE,
                        EXECUTION_UNAVAILABLE_ERROR_MESSAGE,
                        failedAt
                );
                batchExecution.markRemainingSkippedAfter(itemExecution.order(), failedAt);
                batchExecution.markFailed(failedAt);
                return;
            } catch (GeminiExecutionException exception) {
                Instant failedAt = Instant.now();
                batchExecution.markItemFailed(
                        itemExecution.order(),
                        "",
                        null,
                        false,
                        EXECUTION_FAILED_ERROR_CODE,
                        EXECUTION_START_ERROR_MESSAGE,
                        failedAt
                );
                batchExecution.markRemainingSkippedAfter(itemExecution.order(), failedAt);
                batchExecution.markFailed(failedAt);
                return;
            }
        }
        batchExecution.markSucceeded(Instant.now());
    }

    private GeminiBatchItemResultResponse toItemResultResponse(GeminiBatchItemExecutionSnapshot snapshot) {
        return new GeminiBatchItemResultResponse(
                snapshot.order(),
                snapshot.provider(),
                snapshot.model(),
                snapshot.prompt(),
                snapshot.status(),
                snapshot.output(),
                snapshot.exitCode(),
                snapshot.timedOut(),
                snapshot.truncated(),
                snapshot.errorCode(),
                snapshot.errorMessage()
        );
    }

    private List<GeminiBatchItemExecution> createItemExecutions(List<GeminiBatchPromptItemRequest> prompts) {
        if (prompts == null || prompts.isEmpty()) {
            throw new InvalidGeminiBatchRequestException("Prompts must not be empty.");
        }
        List<GeminiBatchItemExecution> itemExecutions = new ArrayList<>();
        Set<Integer> seenOrders = new HashSet<>();
        for (GeminiBatchPromptItemRequest promptItemRequest : prompts) {
            if (promptItemRequest == null) {
                throw new InvalidGeminiBatchRequestException("Prompts must not contain null items.");
            }
            Integer order = promptItemRequest.order();
            if (order == null || order <= 0) {
                throw new InvalidGeminiBatchRequestException("Prompt item order must be greater than 0.");
            }
            String prompt = promptItemRequest.prompt();
            if (prompt == null || prompt.isBlank()) {
                throw new InvalidGeminiBatchRequestException("Prompt item prompt must not be blank.");
            }
            ExecutionProvider provider = promptItemRequest.provider();
            if (provider == null) {
                throw new InvalidGeminiBatchRequestException("Prompt item provider must not be null.");
            }
            String model = resolveModel(provider, promptItemRequest.model());
            if (!seenOrders.add(order)) {
                throw new InvalidGeminiBatchRequestException("Duplicate prompt order values are not allowed.");
            }
            itemExecutions.add(new GeminiBatchItemExecution(order, provider, model, prompt));
        }
        itemExecutions.sort(Comparator.comparingInt(GeminiBatchItemExecution::order));
        return itemExecutions;
    }

    private String resolveModel(ExecutionProvider provider, String model) {
        if (model != null && model.isBlank()) {
            throw new InvalidGeminiBatchRequestException("Prompt item model must not be blank.");
        }
        if (model != null) {
            return model.trim();
        }
        return provider == ExecutionProvider.CODEX
                ? executionDefaultsProperties.getCodexModel().trim()
                : executionDefaultsProperties.getGeminiModel().trim();
    }

    private List<String> buildCommand(GeminiBatchItemExecution itemExecution) {
        return itemExecution.provider() == ExecutionProvider.CODEX
                ? buildCodexCommand(itemExecution.prompt(), itemExecution.model())
                : buildGeminiCommand(itemExecution.prompt(), itemExecution.model());
    }

    private List<String> buildGeminiCommand(String prompt, String model) {
        return List.of(
                GEMINI_EXECUTABLE,
                GEMINI_MODEL_FLAG,
                model,
                GEMINI_PROMPT_FLAG,
                prompt,
                GEMINI_OUTPUT_FORMAT_FLAG,
                GEMINI_JSON_OUTPUT_FORMAT,
                GEMINI_YOLO_APPROVAL_MODE_FLAG
        );
    }

    private List<String> buildCodexCommand(String prompt, String model) {
        return List.of(
                CODEX_EXECUTABLE,
                CODEX_EXEC_COMMAND,
                CODEX_MODEL_FLAG,
                model,
                CODEX_FULL_AUTO_FLAG,
                CODEX_SKIP_GIT_REPO_CHECK_FLAG,
                prompt
        );
    }

    private GeminiBatchExecution getRequiredBatch(String batchId) {
        UUID parsedBatchId;
        try {
            parsedBatchId = UUID.fromString(batchId);
        } catch (IllegalArgumentException exception) {
            throw new InvalidGeminiBatchRequestException("Batch id is invalid.");
        }
        GeminiBatchExecution batchExecution = batches.get(parsedBatchId);
        if (batchExecution == null || batchExecution.isExpired(sessionProperties.getIdleTimeout(), Instant.now())) {
            batches.remove(parsedBatchId);
            throw new GeminiBatchNotFoundException("Batch was not found.");
        }
        return batchExecution;
    }

    private Path validateWorkingDirectory(String workingDirectory) {
        Path requestedPath;
        try {
            requestedPath = Path.of(workingDirectory);
        } catch (InvalidPathException exception) {
            throw new InvalidWorkingDirectoryException("Working directory is invalid.");
        }

        if (!requestedPath.isAbsolute()) {
            throw new InvalidWorkingDirectoryException("Working directory must be an absolute path.");
        }

        Path normalizedPath;
        try {
            normalizedPath = requestedPath.toRealPath();
        } catch (IOException exception) {
            throw new InvalidWorkingDirectoryException("Working directory does not exist.");
        }

        if (!Files.isDirectory(normalizedPath)) {
            throw new InvalidWorkingDirectoryException("Working directory must be a directory.");
        }
        return normalizedPath;
    }

    private void evictExpiredBatches() {
        Instant now = Instant.now();
        batches.entrySet().removeIf(entry -> entry.getValue().isExpired(sessionProperties.getIdleTimeout(), now));
    }
}
