package com.camal.terminalpromptmoderator.api.dto;

public record ApiValidationErrorResponse(
        String field,
        String message
) {
}
