package com.camal.terminalpromptmoderator.service;

import java.util.List;

record GeminiBatchExecutionSnapshot(
        String batchId,
        String overallStatus,
        String workingDirectory,
        List<GeminiBatchItemExecutionSnapshot> itemResults
) {
}
