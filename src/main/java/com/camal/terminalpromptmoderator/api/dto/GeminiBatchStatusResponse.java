package com.camal.terminalpromptmoderator.api.dto;

import java.util.List;

public record GeminiBatchStatusResponse(
        boolean success,
        String batchId,
        String overallStatus,
        String workingDirectory,
        List<GeminiBatchItemResultResponse> itemResults
) {
}
