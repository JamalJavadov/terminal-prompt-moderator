package com.camal.terminalpromptmoderator.api.dto;

import java.util.List;

public record ApiErrorResponse(
        boolean success,
        String error,
        String message,
        List<ApiValidationErrorResponse> validationErrors
) {
}
