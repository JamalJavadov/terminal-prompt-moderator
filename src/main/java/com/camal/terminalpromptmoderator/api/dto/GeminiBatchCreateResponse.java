package com.camal.terminalpromptmoderator.api.dto;

public record GeminiBatchCreateResponse(
        boolean success,
        String batchId,
        String overallStatus,
        int totalPromptCount,
        String workingDirectory
) {
}
