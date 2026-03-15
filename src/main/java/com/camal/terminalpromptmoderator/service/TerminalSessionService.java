package com.camal.terminalpromptmoderator.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionCreateResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionStatusResponse;
import com.camal.terminalpromptmoderator.support.GeminiExecutionException;
import com.camal.terminalpromptmoderator.support.GeminiExecutionNotFoundException;
import com.camal.terminalpromptmoderator.support.InvalidExecutionIdException;
import com.camal.terminalpromptmoderator.support.InvalidWorkingDirectoryException;

@Service
public class TerminalSessionService {

    private static final String GEMINI_EXECUTABLE = "gemini";
    private static final String GEMINI_MODEL_FLAG = "--model";
    private static final String GEMINI_PROMPT_FLAG = "-p";
    private static final String GEMINI_OUTPUT_FORMAT_FLAG = "--output-format";
    private static final String GEMINI_JSON_OUTPUT_FORMAT = "json";
    private static final String GEMINI_YOLO_APPROVAL_MODE_FLAG = "--approval-mode=yolo";
    private static final String EXECUTION_FAILED_ERROR_CODE = "GEMINI_EXECUTION_FAILED";
    private static final String EXECUTION_FAILED_ERROR_MESSAGE = "Gemini CLI execution failed.";
    private static final String EXECUTION_TIMED_OUT_ERROR_CODE = "GEMINI_EXECUTION_TIMED_OUT";
    private static final String EXECUTION_TIMED_OUT_ERROR_MESSAGE = "Gemini CLI execution timed out.";
    private static final String OUTPUT_CAPTURE_ERROR_MESSAGE = "Unable to capture Gemini CLI output.";

    private final ProcessCommandExecutor processCommandExecutor;
    private final TerminalSessionProperties sessionProperties;
    private final GeminiExecutionProperties executionProperties;
    private final ConcurrentMap<UUID, GeminiExecution> executions;
    private final ExecutorService executionExecutor;
    private final ScheduledExecutorService timeoutExecutor;

    @Autowired
    public TerminalSessionService(
            ProcessCommandExecutor processCommandExecutor,
            TerminalSessionProperties sessionProperties,
            GeminiExecutionProperties executionProperties
    ) {
        this(
                processCommandExecutor,
                sessionProperties,
                executionProperties,
                new ConcurrentHashMap<>(),
                Executors.newCachedThreadPool(),
                Executors.newSingleThreadScheduledExecutor()
        );
    }

    TerminalSessionService(
            ProcessCommandExecutor processCommandExecutor,
            TerminalSessionProperties sessionProperties,
            GeminiExecutionProperties executionProperties,
            ConcurrentMap<UUID, GeminiExecution> executions,
            ExecutorService executionExecutor,
            ScheduledExecutorService timeoutExecutor
    ) {
        this.processCommandExecutor = processCommandExecutor;
        this.sessionProperties = sessionProperties;
        this.executionProperties = executionProperties;
        this.executions = executions;
        this.executionExecutor = executionExecutor;
        this.timeoutExecutor = timeoutExecutor;
    }

    public GeminiExecutionCreateResponse createExecution(String workingDirectory, String prompt) {
        evictExpiredExecutions();
        Path normalizedWorkingDirectory = validateWorkingDirectory(workingDirectory);
        UUID executionId = UUID.randomUUID();
        GeminiExecution execution = new GeminiExecution(
                executionId,
                normalizedWorkingDirectory,
                prompt,
                executionProperties.getModel(),
                executionProperties.getMaxOutputBytes(),
                Instant.now()
        );
        Process process = processCommandExecutor.start(normalizedWorkingDirectory, buildCommand(prompt));
        execution.markRunning(process, Instant.now());
        executions.put(executionId, execution);

        try {
            Future<?> outputReader = executionExecutor.submit(() -> readStream(execution, process.getInputStream()));
            executionExecutor.submit(() -> monitorExecution(execution, process, outputReader));
            timeoutExecutor.schedule(
                    () -> timeoutExecution(execution, process),
                    executionProperties.getTimeout().toMillis(),
                    TimeUnit.MILLISECONDS
            );
        } catch (RuntimeException exception) {
            executions.remove(executionId);
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        }

        return new GeminiExecutionCreateResponse(
                true,
                executionId.toString(),
                GeminiExecutionStatus.RUNNING.name(),
                normalizedWorkingDirectory.toString(),
                null
        );
    }

    public GeminiExecutionStatusResponse getExecution(String executionId) {
        evictExpiredExecutions();
        GeminiExecution execution = getRequiredExecution(executionId);
        execution.touch(Instant.now());
        GeminiExecutionSnapshot snapshot = execution.snapshot();
        return new GeminiExecutionStatusResponse(
                true,
                snapshot.executionId(),
                snapshot.status(),
                snapshot.workingDirectory(),
                snapshot.model(),
                snapshot.createdAt(),
                snapshot.startedAt(),
                snapshot.finishedAt(),
                snapshot.lastUpdatedAt(),
                snapshot.output(),
                snapshot.timedOut(),
                snapshot.truncated(),
                snapshot.exitCode(),
                snapshot.errorCode(),
                snapshot.errorMessage()
        );
    }

    @PreDestroy
    void shutdownExecutors() {
        executionExecutor.shutdownNow();
        timeoutExecutor.shutdownNow();
    }

    private void monitorExecution(
            GeminiExecution execution,
            Process process,
            Future<?> outputReader
    ) {
        try {
            int exitCode = process.waitFor();
            awaitReader(outputReader);
            if (execution.isTimedOut()) {
                execution.recordExitCode(exitCode, Instant.now());
                return;
            }
            if (exitCode == 0) {
                execution.markSucceeded(exitCode, Instant.now());
            } else {
                execution.markFailed(EXECUTION_FAILED_ERROR_CODE, EXECUTION_FAILED_ERROR_MESSAGE, exitCode, Instant.now());
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            execution.markFailed(EXECUTION_FAILED_ERROR_CODE, EXECUTION_FAILED_ERROR_MESSAGE, null, Instant.now());
        } catch (ExecutionException exception) {
            execution.markFailed(EXECUTION_FAILED_ERROR_CODE, OUTPUT_CAPTURE_ERROR_MESSAGE, null, Instant.now());
        } catch (RuntimeException exception) {
            execution.markFailed(EXECUTION_FAILED_ERROR_CODE, EXECUTION_FAILED_ERROR_MESSAGE, null, Instant.now());
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private void timeoutExecution(GeminiExecution execution, Process process) {
        if (!process.isAlive()) {
            return;
        }
        boolean timedOut = execution.markTimedOut(
                EXECUTION_TIMED_OUT_ERROR_CODE,
                EXECUTION_TIMED_OUT_ERROR_MESSAGE,
                Instant.now()
        );
        if (timedOut) {
            process.destroyForcibly();
        }
    }

    private void readStream(GeminiExecution execution, InputStream inputStream) {
        try (InputStream stream = inputStream) {
            byte[] buffer = new byte[1024];
            int bytesRead;
            while ((bytesRead = stream.read(buffer)) != -1) {
                execution.appendOutput(buffer, bytesRead, Instant.now());
            }
        } catch (IOException exception) {
            execution.markFailed(EXECUTION_FAILED_ERROR_CODE, OUTPUT_CAPTURE_ERROR_MESSAGE, null, Instant.now());
        }
    }

    private void awaitReader(Future<?> future) throws ExecutionException, InterruptedException {
        future.get();
    }

    private List<String> buildCommand(String prompt) {
        return List.of(
                GEMINI_EXECUTABLE,
                GEMINI_MODEL_FLAG,
                executionProperties.getModel(),
                GEMINI_PROMPT_FLAG,
                prompt,
                GEMINI_OUTPUT_FORMAT_FLAG,
                GEMINI_JSON_OUTPUT_FORMAT,
                GEMINI_YOLO_APPROVAL_MODE_FLAG
        );
    }

    private GeminiExecution getRequiredExecution(String executionId) {
        UUID parsedExecutionId = parseExecutionId(executionId);
        GeminiExecution execution = executions.get(parsedExecutionId);
        if (execution == null || execution.isExpired(sessionProperties.getIdleTimeout(), Instant.now())) {
            executions.remove(parsedExecutionId);
            throw new GeminiExecutionNotFoundException("Execution was not found.");
        }
        return execution;
    }

    private UUID parseExecutionId(String executionId) {
        try {
            return UUID.fromString(executionId);
        } catch (IllegalArgumentException exception) {
            throw new InvalidExecutionIdException("Execution id is invalid.");
        }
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

    private void evictExpiredExecutions() {
        Instant now = Instant.now();
        executions.entrySet().removeIf(entry -> entry.getValue().isExpired(sessionProperties.getIdleTimeout(), now));
    }
}
