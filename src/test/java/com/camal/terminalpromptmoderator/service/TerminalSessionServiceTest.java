package com.camal.terminalpromptmoderator.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.camal.terminalpromptmoderator.TestProcess;
import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionCreateResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionStatusResponse;
import com.camal.terminalpromptmoderator.support.GeminiExecutionNotFoundException;
import com.camal.terminalpromptmoderator.support.InvalidWorkingDirectoryException;

class TerminalSessionServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void executionCreationSucceedsForValidDirectory() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Inspect files");

            assertTrue(response.success());
            assertEquals("RUNNING", response.status());
            assertEquals(workingDirectory.toRealPath().toString(), response.workingDirectory());
            verify(processCommandExecutor).start(
                    eq(workingDirectory.toRealPath()),
                    argThat(command -> command.equals(List.of(
                            "gemini",
                            "--model",
                            "gemini-3-flash-preview",
                            "-p",
                            "Inspect files",
                            "--output-format",
                            "json",
                            "--approval-mode=yolo"
                    )))
            );
        } finally {
            process.finish(0);
            service.shutdownExecutors();
        }
    }

    @Test
    void normalizedDirectoryWithinAllowedRootIsAccepted() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path workingDirectory = Files.createDirectory(allowedRoot.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(
                    workingDirectory.resolve("..").resolve("workspace").toString(),
                    "Inspect files"
            );

            assertTrue(response.success());
            assertEquals(workingDirectory.toRealPath().toString(), response.workingDirectory());
            verify(processCommandExecutor).start(eq(workingDirectory.toRealPath()), any());
        } finally {
            process.finish(0);
            service.shutdownExecutors();
        }
    }

    @Test
    void existingAbsoluteDirectoryIsAcceptedWithoutRestriction() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );
        Path workingDirectory = Files.createTempDirectory("terminal-prompt-moderator-anywhere");
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Inspect");

            assertTrue(response.success());
            assertEquals(workingDirectory.toRealPath().toString(), response.workingDirectory());
        } finally {
            process.finish(0);
            service.shutdownExecutors();
        }
    }

    @Test
    void missingDirectoryIsRejected() {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );
        Path missingDirectory = tempDir.resolve("missing");

        try {
            InvalidWorkingDirectoryException exception = assertThrows(
                    InvalidWorkingDirectoryException.class,
                    () -> service.createExecution(missingDirectory.toString(), "Inspect")
            );

            assertEquals("Working directory does not exist.", exception.getMessage());
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void filePathIsRejected() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );
        Path file = Files.writeString(tempDir.resolve("file.txt"), "data");

        try {
            InvalidWorkingDirectoryException exception = assertThrows(
                    InvalidWorkingDirectoryException.class,
                    () -> service.createExecution(file.toString(), "Inspect")
            );

            assertEquals("Working directory must be a directory.", exception.getMessage());
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void relativePathIsRejected() {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );

        try {
            InvalidWorkingDirectoryException exception = assertThrows(
                    InvalidWorkingDirectoryException.class,
                    () -> service.createExecution("workspace", "Inspect")
            );

            assertEquals("Working directory must be an absolute path.", exception.getMessage());
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void unknownExecutionReturnsNotFound() {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );

        try {
            assertThrows(GeminiExecutionNotFoundException.class, () -> service.getExecution("95d39ed3-1325-4d37-ae4d-57d26f1ea321"));
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void nonZeroExitMarksExecutionFailedAndPreservesOutput() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256)
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Run with auth");
            process.writeStdout("Please set an Auth method before running Gemini CLI.");
            process.finish(1);

            GeminiExecutionStatusResponse statusResponse = waitForTerminalStatus(service, response.executionId());

            assertEquals("FAILED", statusResponse.status());
            assertEquals(1, statusResponse.exitCode());
            assertEquals("GEMINI_EXECUTION_FAILED", statusResponse.errorCode());
            assertEquals("Gemini CLI execution failed.", statusResponse.errorMessage());
            assertTrue(statusResponse.output().contains("Please set an Auth method before running Gemini CLI."));
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void timeoutPathIsHandled() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofMillis(100), 128)
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Run a long task");
            process.writeStdout("{\"response\":\"Partial output");

            GeminiExecutionStatusResponse statusResponse = waitForTerminalStatus(service, response.executionId());

            assertEquals("TIMED_OUT", statusResponse.status());
            assertTrue(statusResponse.timedOut());
            assertEquals("GEMINI_EXECUTION_TIMED_OUT", statusResponse.errorCode());
            assertEquals("Gemini CLI execution timed out.", statusResponse.errorMessage());
            assertTrue(statusResponse.output().contains("Partial output"));
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void outputIsTruncatedWhenConfiguredLimitIsExceeded() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 16)
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Return a huge answer");
            String fullStdout = "abcdefghijklmnopqrstuvwxyz0123456789";
            process.writeStdout(fullStdout);
            process.finish(0);

            GeminiExecutionStatusResponse statusResponse = waitForTerminalStatus(service, response.executionId());

            assertEquals("SUCCEEDED", statusResponse.status());
            assertEquals(0, statusResponse.exitCode());
            assertEquals("abcdefghijklmnop", statusResponse.output());
            assertTrue(statusResponse.truncated());
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void exitZeroReturnsFullStdoutEvenWhenOutputIsNotJson() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256)
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Run with invalid json");
            process.writeStdout("not-json");
            process.finish(0);

            GeminiExecutionStatusResponse statusResponse = waitForTerminalStatus(service, response.executionId());

            assertEquals("SUCCEEDED", statusResponse.status());
            assertEquals(0, statusResponse.exitCode());
            assertEquals("not-json", statusResponse.output());
            assertEquals(null, statusResponse.errorCode());
            assertEquals(null, statusResponse.errorMessage());
        } finally {
            service.shutdownExecutors();
        }
    }

    @Test
    void configuredModelOverrideIsUsed() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128, "gemini-3.1-pro-preview")
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            service.createExecution(workingDirectory.toString(), "Inspect files");

            verify(processCommandExecutor).start(
                    eq(workingDirectory.toRealPath()),
                    argThat(command -> command.equals(List.of(
                            "gemini",
                            "--model",
                            "gemini-3.1-pro-preview",
                            "-p",
                            "Inspect files",
                            "--output-format",
                            "json",
                            "--approval-mode=yolo"
                    )))
            );
        } finally {
            process.finish(0);
            service.shutdownExecutors();
        }
    }

    @Test
    void runningExecutionStatusIncludesModelAndTimestamps() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        TerminalSessionService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 128)
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            GeminiExecutionCreateResponse response = service.createExecution(workingDirectory.toString(), "Inspect files");

            GeminiExecutionStatusResponse statusResponse = service.getExecution(response.executionId());

            assertEquals("RUNNING", statusResponse.status());
            assertEquals("gemini-3-flash-preview", statusResponse.model());
            assertTrue(statusResponse.createdAt() != null);
            assertTrue(statusResponse.startedAt() != null);
            assertEquals(null, statusResponse.finishedAt());
            assertTrue(statusResponse.lastUpdatedAt() != null);
        } finally {
            process.finish(0);
            service.shutdownExecutors();
        }
    }

    private TerminalSessionService service(
            ProcessCommandExecutor processCommandExecutor,
            TerminalSessionProperties sessionProperties,
            GeminiExecutionProperties executionProperties
    ) {
        return new TerminalSessionService(
                processCommandExecutor,
                sessionProperties,
                executionProperties,
                new ConcurrentHashMap<>(),
                Executors.newCachedThreadPool(),
                Executors.newSingleThreadScheduledExecutor()
        );
    }

    private TerminalSessionProperties sessionProperties() {
        TerminalSessionProperties properties = new TerminalSessionProperties();
        properties.setIdleTimeout(Duration.ofMinutes(30));
        return properties;
    }

    private GeminiExecutionProperties executionProperties(Duration timeout, int maxOutputBytes) {
        GeminiExecutionProperties properties = new GeminiExecutionProperties();
        properties.setTimeout(timeout);
        properties.setMaxOutputBytes(maxOutputBytes);
        return properties;
    }

    private GeminiExecutionProperties executionProperties(Duration timeout, int maxOutputBytes, String model) {
        GeminiExecutionProperties properties = executionProperties(timeout, maxOutputBytes);
        properties.setModel(model);
        return properties;
    }

    private GeminiExecutionStatusResponse waitForTerminalStatus(TerminalSessionService service, String executionId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            GeminiExecutionStatusResponse response = service.getExecution(executionId);
            if (!"RUNNING".equals(response.status()) && !"QUEUED".equals(response.status())) {
                return response;
            }
            Thread.sleep(10);
        }
        return service.getExecution(executionId);
    }
}
