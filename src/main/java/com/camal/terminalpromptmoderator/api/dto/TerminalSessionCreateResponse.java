package com.camal.terminalpromptmoderator.api.dto;

public record TerminalSessionCreateResponse(
        boolean success,
        String sessionId,
        String workingDirectory,
        String error
) {
}
