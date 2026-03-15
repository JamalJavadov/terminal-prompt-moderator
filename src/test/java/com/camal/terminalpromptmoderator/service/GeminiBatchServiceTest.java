package com.camal.terminalpromptmoderator.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.camal.terminalpromptmoderator.api.dto.GeminiBatchCreateResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchPromptItemRequest;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchStatusResponse;
import com.camal.terminalpromptmoderator.service.ProcessCommandExecutor.ProcessExecutionResult;
import com.camal.terminalpromptmoderator.support.GeminiBatchNotFoundException;
import com.camal.terminalpromptmoderator.support.InvalidGeminiBatchRequestException;

class GeminiBatchServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void batchExecutesPromptsInSortedOrder() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        List<String> executedPrompts = new CopyOnWriteArrayList<>();

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenAnswer(invocation -> {
                    List<String> command = invocation.getArgument(1);
                    executedPrompts.add(promptFrom(command));
                    return new ProcessExecutionResult(0, promptFrom(command) + " output", false, false);
                });

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(
                            new GeminiBatchPromptItemRequest(2, ExecutionProvider.CODEX, null, "second task"),
                            new GeminiBatchPromptItemRequest(1, ExecutionProvider.GEMINI, null, "first task")
                    )
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("RUNNING", response.overallStatus());
            assertEquals("SUCCEEDED", statusResponse.overallStatus());
            assertEquals(List.of("first task", "second task"), executedPrompts);
            assertEquals(ExecutionProvider.GEMINI, statusResponse.itemResults().get(0).provider());
            assertEquals("gemini-3.1-pro-preview", statusResponse.itemResults().get(0).model());
            assertEquals(ExecutionProvider.CODEX, statusResponse.itemResults().get(1).provider());
            assertEquals("gpt-5.4", statusResponse.itemResults().get(1).model());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void secondPromptDoesNotStartBeforeFirstCompletes() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch allowFirstToFinish = new CountDownLatch(1);
        AtomicBoolean secondStarted = new AtomicBoolean(false);

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenAnswer(invocation -> {
                    String prompt = promptFrom(invocation.getArgument(1));
                    if ("first task".equals(prompt)) {
                        firstStarted.countDown();
                        if (!allowFirstToFinish.await(2, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("First prompt did not finish in time.");
                        }
                        return new ProcessExecutionResult(0, "first output", false, false);
                    }
                    secondStarted.set(true);
                    return new ProcessExecutionResult(0, "second output", false, false);
                });

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(
                            new GeminiBatchPromptItemRequest(1, ExecutionProvider.GEMINI, null, "first task"),
                            new GeminiBatchPromptItemRequest(2, ExecutionProvider.CODEX, null, "second task")
                    )
            );

            assertTrue(firstStarted.await(1, TimeUnit.SECONDS));
            GeminiBatchStatusResponse runningResponse = service.getBatch(response.batchId());

            assertEquals("RUNNING", runningResponse.overallStatus());
            assertEquals("RUNNING", runningResponse.itemResults().get(0).status());
            assertEquals("QUEUED", runningResponse.itemResults().get(1).status());
            assertFalse(secondStarted.get());

            allowFirstToFinish.countDown();

            GeminiBatchStatusResponse completedResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("SUCCEEDED", completedResponse.overallStatus());
            assertTrue(secondStarted.get());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void providerRoutingBuildsGeminiCommandWithExplicitModel() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        List<List<String>> commands = new CopyOnWriteArrayList<>();

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenAnswer(invocation -> {
                    commands.add(invocation.getArgument(1));
                    return new ProcessExecutionResult(0, "output", false, false);
                });

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(new GeminiBatchPromptItemRequest(1, ExecutionProvider.GEMINI, null, "first task"))
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("SUCCEEDED", statusResponse.overallStatus());
            assertEquals(List.of(
                    "gemini",
                    "--model",
                    "gemini-3.1-pro-preview",
                    "-p",
                    "first task",
                    "--output-format",
                    "json",
                    "--approval-mode=yolo"
            ), commands.get(0));
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void providerRoutingBuildsCodexCommandWithExplicitModel() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        List<List<String>> commands = new CopyOnWriteArrayList<>();

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenAnswer(invocation -> {
                    commands.add(invocation.getArgument(1));
                    return new ProcessExecutionResult(0, "output", false, false);
                });

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(new GeminiBatchPromptItemRequest(1, ExecutionProvider.CODEX, null, "first task"))
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("SUCCEEDED", statusResponse.overallStatus());
            assertEquals(List.of(
                    "codex",
                    "exec",
                    "--model",
                    "gpt-5.4",
                    "--full-auto",
                    "--skip-git-repo-check",
                    "first task"
            ), commands.get(0));
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void perItemModelOverrideWorks() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        List<List<String>> commands = new CopyOnWriteArrayList<>();

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenAnswer(invocation -> {
                    commands.add(invocation.getArgument(1));
                    return new ProcessExecutionResult(0, "output", false, false);
                });

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(
                            new GeminiBatchPromptItemRequest(1, ExecutionProvider.CODEX, "gpt-5.5", "first task"),
                            new GeminiBatchPromptItemRequest(2, ExecutionProvider.GEMINI, "gemini-3.2-pro-preview", "second task")
                    )
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("SUCCEEDED", statusResponse.overallStatus());
            assertEquals("gpt-5.5", statusResponse.itemResults().get(0).model());
            assertEquals("gemini-3.2-pro-preview", statusResponse.itemResults().get(1).model());
            assertEquals("gpt-5.5", commands.get(0).get(3));
            assertEquals("gemini-3.2-pro-preview", commands.get(1).get(2));
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void duplicateOrdersAreRejected() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));

        try {
            InvalidGeminiBatchRequestException exception = assertThrows(
                    InvalidGeminiBatchRequestException.class,
                    () -> service.createBatch(
                            workingDirectory.toString(),
                            List.of(
                                    new GeminiBatchPromptItemRequest(1, ExecutionProvider.GEMINI, null, "first task"),
                                    new GeminiBatchPromptItemRequest(1, ExecutionProvider.CODEX, null, "second task")
                            )
                    )
            );

            assertEquals("Duplicate prompt order values are not allowed.", exception.getMessage());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void blankModelIsRejected() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));

        try {
            InvalidGeminiBatchRequestException exception = assertThrows(
                    InvalidGeminiBatchRequestException.class,
                    () -> service.createBatch(
                            workingDirectory.toString(),
                            List.of(new GeminiBatchPromptItemRequest(1, ExecutionProvider.CODEX, " ", "first task"))
                    )
            );

            assertEquals("Prompt item model must not be blank.", exception.getMessage());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void itemFailureStopsBatchAndSkipsRemainingItems() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));
        List<String> executedPrompts = new CopyOnWriteArrayList<>();

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenAnswer(invocation -> {
                    String prompt = promptFrom(invocation.getArgument(1));
                    executedPrompts.add(prompt);
                    if ("second task".equals(prompt)) {
                        return new ProcessExecutionResult(3, "second failure", false, false);
                    }
                    return new ProcessExecutionResult(0, prompt + " output", false, false);
                });

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(
                            new GeminiBatchPromptItemRequest(1, ExecutionProvider.GEMINI, null, "first task"),
                            new GeminiBatchPromptItemRequest(2, ExecutionProvider.CODEX, null, "second task"),
                            new GeminiBatchPromptItemRequest(3, ExecutionProvider.GEMINI, null, "third task")
                    )
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("FAILED", statusResponse.overallStatus());
            assertEquals(List.of("first task", "second task"), executedPrompts);
            assertEquals("SUCCEEDED", statusResponse.itemResults().get(0).status());
            assertEquals("FAILED", statusResponse.itemResults().get(1).status());
            assertEquals(3, statusResponse.itemResults().get(1).exitCode());
            assertEquals("EXECUTION_FAILED", statusResponse.itemResults().get(1).errorCode());
            assertEquals("SKIPPED", statusResponse.itemResults().get(2).status());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void timeoutPathIsHandled() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenReturn(new ProcessExecutionResult(null, "partial output", true, false));

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(
                            new GeminiBatchPromptItemRequest(1, ExecutionProvider.GEMINI, null, "first task"),
                            new GeminiBatchPromptItemRequest(2, ExecutionProvider.CODEX, null, "second task")
                    )
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("TIMED_OUT", statusResponse.overallStatus());
            assertEquals("TIMED_OUT", statusResponse.itemResults().get(0).status());
            assertTrue(statusResponse.itemResults().get(0).timedOut());
            assertEquals("EXECUTION_TIMED_OUT", statusResponse.itemResults().get(0).errorCode());
            assertEquals("SKIPPED", statusResponse.itemResults().get(1).status());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void truncationPathIsHandled() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 32),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createDirectory(tempDir.resolve("workspace"));

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(32)))
                .thenReturn(new ProcessExecutionResult(0, "truncated output", false, true));

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(new GeminiBatchPromptItemRequest(1, ExecutionProvider.CODEX, null, "first task"))
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("SUCCEEDED", statusResponse.overallStatus());
            assertEquals("SUCCEEDED", statusResponse.itemResults().get(0).status());
            assertTrue(statusResponse.itemResults().get(0).truncated());
            assertEquals(0, statusResponse.itemResults().get(0).exitCode());
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void unknownBatchReturnsNotFound() {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );

        try {
            assertThrows(GeminiBatchNotFoundException.class, () -> service.getBatch(UUID.randomUUID().toString()));
        } finally {
            service.shutdownExecutor();
        }
    }

    @Test
    void existingAbsoluteDirectoryIsAcceptedWithoutRestriction() throws Exception {
        ProcessCommandExecutor processCommandExecutor = mock(ProcessCommandExecutor.class);
        GeminiBatchService service = service(
                processCommandExecutor,
                sessionProperties(),
                executionProperties(Duration.ofSeconds(2), 256),
                executionDefaultsProperties()
        );
        Path workingDirectory = Files.createTempDirectory("terminal-prompt-moderator-batch-anywhere");

        when(processCommandExecutor.execute(any(), any(), eq(Duration.ofSeconds(2)), eq(256)))
                .thenReturn(new ProcessExecutionResult(0, "output", false, false));

        try {
            GeminiBatchCreateResponse response = service.createBatch(
                    workingDirectory.toString(),
                    List.of(new GeminiBatchPromptItemRequest(1, ExecutionProvider.CODEX, null, "first task"))
            );

            GeminiBatchStatusResponse statusResponse = waitForBatchStatus(service, response.batchId());

            assertEquals("SUCCEEDED", statusResponse.overallStatus());
            assertEquals(workingDirectory.toRealPath().toString(), response.workingDirectory());
        } finally {
            service.shutdownExecutor();
        }
    }

    private GeminiBatchService service(
            ProcessCommandExecutor processCommandExecutor,
            TerminalSessionProperties sessionProperties,
            GeminiExecutionProperties executionProperties,
            ExecutionDefaultsProperties executionDefaultsProperties
    ) {
        return new GeminiBatchService(
                processCommandExecutor,
                sessionProperties,
                executionProperties,
                executionDefaultsProperties,
                new ConcurrentHashMap<>(),
                Executors.newCachedThreadPool()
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

    private ExecutionDefaultsProperties executionDefaultsProperties() {
        return new ExecutionDefaultsProperties();
    }

    private String promptFrom(List<String> command) {
        return command.contains("-p")
                ? command.get(command.indexOf("-p") + 1)
                : command.get(command.size() - 1);
    }

    private GeminiBatchStatusResponse waitForBatchStatus(GeminiBatchService service, String batchId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            GeminiBatchStatusResponse response = service.getBatch(batchId);
            if (!"RUNNING".equals(response.overallStatus()) && !"QUEUED".equals(response.overallStatus())) {
                return response;
            }
            Thread.sleep(10);
        }
        return service.getBatch(batchId);
    }
}
