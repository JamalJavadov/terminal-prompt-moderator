package com.camal.terminalpromptmoderator.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.camal.terminalpromptmoderator.service.ProcessCommandExecutor.ProcessExecutionResult;

class ProcessCommandExecutorTest {

    private final ProcessCommandExecutor processCommandExecutor = new ProcessCommandExecutor();

    @Test
    void timeoutPathIsHandled() {
        ProcessExecutionResult result = processCommandExecutor.execute(
                Path.of(System.getProperty("user.dir")),
                List.of("/bin/sleep", "2"),
                Duration.ofMillis(100),
                4096
        );

        assertTrue(result.timedOut());
        assertNull(result.exitCode());
        assertFalse(result.truncated());
    }

    @Test
    void outputTruncationPathIsHandled() {
        ProcessExecutionResult result = processCommandExecutor.execute(
                Path.of(System.getProperty("user.dir")),
                List.of("/usr/bin/seq", "1", "5000"),
                Duration.ofSeconds(3),
                64
        );

        assertFalse(result.timedOut());
        assertNotNull(result.exitCode());
        assertTrue(result.truncated());
        assertFalse(result.output().isBlank());
    }
}
