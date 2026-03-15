package com.camal.terminalpromptmoderator.api.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record GeminiBatchCreateRequest(
        @NotBlank(message = "workingDirectory must not be blank")
        String workingDirectory,
        @NotEmpty(message = "prompts must not be empty")
        List<@NotNull(message = "prompts must not contain null items") @Valid GeminiBatchPromptItemRequest> prompts
) {
}
