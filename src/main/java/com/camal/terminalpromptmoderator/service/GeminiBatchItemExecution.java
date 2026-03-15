package com.camal.terminalpromptmoderator.service;

final class GeminiBatchItemExecution {

    private final int order;
    private final ExecutionProvider provider;
    private final String model;
    private final String prompt;
    private GeminiBatchStatus status;
    private String output;
    private Integer exitCode;
    private boolean timedOut;
    private boolean truncated;
    private String errorCode;
    private String errorMessage;

    GeminiBatchItemExecution(int order, ExecutionProvider provider, String model, String prompt) {
        this.order = order;
        this.provider = provider;
        this.model = model;
        this.prompt = prompt;
        this.status = GeminiBatchStatus.QUEUED;
        this.output = "";
    }

    int order() {
        return order;
    }

    String prompt() {
        return prompt;
    }

    ExecutionProvider provider() {
        return provider;
    }

    String model() {
        return model;
    }

    void markRunning() {
        status = GeminiBatchStatus.RUNNING;
    }

    void markSucceeded(String output, Integer exitCode, boolean truncated) {
        status = GeminiBatchStatus.SUCCEEDED;
        this.output = output;
        this.exitCode = exitCode;
        this.timedOut = false;
        this.truncated = truncated;
        this.errorCode = null;
        this.errorMessage = null;
    }

    void markFailed(String output, Integer exitCode, boolean truncated, String errorCode, String errorMessage) {
        status = GeminiBatchStatus.FAILED;
        this.output = output;
        this.exitCode = exitCode;
        this.timedOut = false;
        this.truncated = truncated;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    void markTimedOut(String output, boolean truncated, String errorCode, String errorMessage) {
        status = GeminiBatchStatus.TIMED_OUT;
        this.output = output;
        this.exitCode = null;
        this.timedOut = true;
        this.truncated = truncated;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    void markSkipped() {
        status = GeminiBatchStatus.SKIPPED;
        output = "";
        exitCode = null;
        timedOut = false;
        truncated = false;
        errorCode = null;
        errorMessage = null;
    }

    GeminiBatchItemExecutionSnapshot snapshot() {
        return new GeminiBatchItemExecutionSnapshot(
                order,
                provider,
                model,
                prompt,
                status.name(),
                output,
                exitCode,
                timedOut,
                truncated,
                errorCode,
                errorMessage
        );
    }
}
