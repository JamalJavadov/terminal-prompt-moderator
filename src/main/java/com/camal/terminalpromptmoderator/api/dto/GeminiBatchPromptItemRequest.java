package com.camal.terminalpromptmoderator.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import com.camal.terminalpromptmoderator.service.ExecutionProvider;

public record GeminiBatchPromptItemRequest(
        @NotNull(message = "order must not be null")
        @Positive(message = "order must be greater than 0")
        Integer order,
        @NotNull(message = "provider must not be null")
        ExecutionProvider provider,
        @Pattern(regexp = ".*\\S.*", message = "model must not be blank")
        String model,
        @NotBlank(message = "prompt must not be blank")
        String prompt
) {
}
