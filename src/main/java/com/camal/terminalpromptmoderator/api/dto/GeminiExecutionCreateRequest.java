package com.camal.terminalpromptmoderator.api.dto;

import jakarta.validation.constraints.NotBlank;

public record GeminiExecutionCreateRequest(
        @NotBlank(message = "workingDirectory must not be blank")
        String workingDirectory,
        @NotBlank(message = "prompt must not be blank")
        String prompt
) {
}
