package com.camal.terminalpromptmoderator.service;

record GeminiBatchItemExecutionSnapshot(
        int order,
        ExecutionProvider provider,
        String model,
        String prompt,
        String status,
        String output,
        Integer exitCode,
        boolean timedOut,
        boolean truncated,
        String errorCode,
        String errorMessage
) {
}
