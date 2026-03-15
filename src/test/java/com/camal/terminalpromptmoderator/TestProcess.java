package com.camal.terminalpromptmoderator;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TestProcess extends Process {

    private final PipedInputStream stdoutInputStream;
    private final PipedOutputStream stdoutOutputStream;
    private final PipedInputStream stderrInputStream;
    private final PipedOutputStream stderrOutputStream;
    private final CountDownLatch completionLatch;
    private final AtomicBoolean alive;
    private volatile int exitCode;

    public TestProcess() throws IOException {
        this.stdoutInputStream = new PipedInputStream();
        this.stdoutOutputStream = new PipedOutputStream(stdoutInputStream);
        this.stderrInputStream = new PipedInputStream();
        this.stderrOutputStream = new PipedOutputStream(stderrInputStream);
        this.completionLatch = new CountDownLatch(1);
        this.alive = new AtomicBoolean(true);
        this.exitCode = 0;
    }

    public void writeStdout(String output) throws IOException {
        stdoutOutputStream.write(output.getBytes(StandardCharsets.UTF_8));
        stdoutOutputStream.flush();
    }

    public void writeStderr(String output) throws IOException {
        stderrOutputStream.write(output.getBytes(StandardCharsets.UTF_8));
        stderrOutputStream.flush();
    }

    public void finish(int exitCode) throws IOException {
        this.exitCode = exitCode;
        if (alive.getAndSet(false)) {
            stdoutOutputStream.close();
            stderrOutputStream.close();
            completionLatch.countDown();
        }
    }

    @Override
    public OutputStream getOutputStream() {
        return OutputStream.nullOutputStream();
    }

    @Override
    public InputStream getInputStream() {
        return stdoutInputStream;
    }

    @Override
    public InputStream getErrorStream() {
        return stderrInputStream;
    }

    @Override
    public int waitFor() throws InterruptedException {
        completionLatch.await();
        return exitCode;
    }

    @Override
    public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
        return completionLatch.await(timeout, unit);
    }

    @Override
    public int exitValue() {
        if (alive.get()) {
            throw new IllegalThreadStateException("Process is still running.");
        }
        return exitCode;
    }

    @Override
    public void destroy() {
        try {
            finish(143);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Override
    public Process destroyForcibly() {
        try {
            finish(137);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        return this;
    }

    @Override
    public boolean isAlive() {
        return alive.get();
    }
}
