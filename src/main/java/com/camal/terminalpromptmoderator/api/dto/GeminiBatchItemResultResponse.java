package com.camal.terminalpromptmoderator.api.dto;

import com.camal.terminalpromptmoderator.service.ExecutionProvider;

public record GeminiBatchItemResultResponse(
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
