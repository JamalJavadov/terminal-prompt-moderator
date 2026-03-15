package com.camal.terminalpromptmoderator.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.camal.terminalpromptmoderator.support.GeminiExecutionException;
import com.camal.terminalpromptmoderator.support.GeminiUnavailableException;

@Service
public class ProcessCommandExecutor {

    private static final Logger log = LoggerFactory.getLogger(ProcessCommandExecutor.class);

    private final ProcessBuilderFactory processBuilderFactory;

    public ProcessCommandExecutor() {
        this(ProcessBuilder::new);
    }

    ProcessCommandExecutor(ProcessBuilderFactory processBuilderFactory) {
        this.processBuilderFactory = processBuilderFactory;
    }

    public Process start(Path workingDirectory, List<String> command) {
        try {
            ProcessBuilder processBuilder = createProcessBuilder(workingDirectory, command);
            processBuilder.redirectErrorStream(true);
            logLaunch(processBuilder, command);
            return processBuilder.start();
        } catch (IOException exception) {
            if (isExecutableMissing(exception)) {
                throw new GeminiUnavailableException("Gemini CLI is unavailable.");
            }
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        }
    }

    public ProcessExecutionResult execute(
            Path workingDirectory,
            List<String> command,
            Duration timeout,
            int maxOutputBytes
    ) {
        ExecutorService outputReaderExecutor = Executors.newSingleThreadExecutor();
        Process process = null;
        try {
            ProcessBuilder processBuilder = createProcessBuilder(workingDirectory, command);
            processBuilder.redirectErrorStream(true);
            logLaunch(processBuilder, command);
            process = processBuilder.start();

            Process runningProcess = process;
            Future<ProcessOutput> outputFuture = outputReaderExecutor.submit(
                    () -> readOutput(runningProcess.getInputStream(), maxOutputBytes)
            );

            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(1, TimeUnit.SECONDS);
                ProcessOutput output = resolveOutput(outputFuture);
                return new ProcessExecutionResult(null, output.value(), true, output.truncated());
            }

            ProcessOutput output = resolveOutput(outputFuture);
            return new ProcessExecutionResult(process.exitValue(), output.value(), false, output.truncated());
        } catch (IOException exception) {
            if (isExecutableMissing(exception)) {
                throw new GeminiUnavailableException("Gemini CLI is unavailable.");
            }
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            outputReaderExecutor.shutdownNow();
        }
    }

    private ProcessBuilder createProcessBuilder(Path workingDirectory, List<String> command) {
        ProcessBuilder processBuilder = processBuilderFactory.create(command);
        processBuilder.directory(workingDirectory.toFile());
        return processBuilder;
    }

    private void logLaunch(ProcessBuilder processBuilder, List<String> command) {
        Map<String, String> environment = processBuilder.environment();
        log.info("Launching Gemini CLI command={} workingDirectory={}", command, processBuilder.directory());
        log.debug(
                "Gemini CLI environment snapshot PATH={} HOME={} SHELL={} USER={}",
                environment.get("PATH"),
                environment.get("HOME"),
                environment.get("SHELL"),
                environment.get("USER")
        );
    }

    private ProcessOutput resolveOutput(Future<ProcessOutput> outputFuture) {
        try {
            return outputFuture.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException ioException) {
                throw new GeminiExecutionException("Unable to execute Gemini CLI.", ioException);
            }
            throw new GeminiExecutionException("Unable to execute Gemini CLI.", exception);
        }
    }

    private ProcessOutput readOutput(InputStream inputStream, int maxOutputBytes) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int totalBytes = 0;
        boolean truncated = false;
        int bytesRead;
        while ((bytesRead = inputStream.read(buffer)) != -1) {
            if (totalBytes < maxOutputBytes) {
                int bytesToWrite = Math.min(bytesRead, maxOutputBytes - totalBytes);
                outputStream.write(buffer, 0, bytesToWrite);
                totalBytes += bytesToWrite;
                if (bytesToWrite < bytesRead) {
                    truncated = true;
                }
            } else {
                truncated = true;
            }
        }
        String output = outputStream.toString(StandardCharsets.UTF_8).stripTrailing();
        return new ProcessOutput(output, truncated);
    }

    private boolean isExecutableMissing(IOException exception) {
        String message = exception.getMessage();
        return message != null && (message.contains("No such file or directory") || message.contains("error=2"));
    }

    private record ProcessOutput(String value, boolean truncated) {
    }

    public record ProcessExecutionResult(
            Integer exitCode,
            String output,
            boolean timedOut,
            boolean truncated
    ) {
    }
}

@FunctionalInterface
interface ProcessBuilderFactory {
    ProcessBuilder create(List<String> command);
}
