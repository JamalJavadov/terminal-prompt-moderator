package com.camal.terminalpromptmoderator.api.dto;

import jakarta.validation.constraints.NotBlank;

public record TerminalSessionCreateRequest(
        @NotBlank(message = "workingDirectory must not be blank")
        String workingDirectory
) {
}
