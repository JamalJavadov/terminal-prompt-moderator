package com.camal.terminalpromptmoderator.support;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import com.camal.terminalpromptmoderator.api.dto.ApiErrorResponse;
import com.camal.terminalpromptmoderator.api.dto.ApiValidationErrorResponse;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidWorkingDirectoryException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidWorkingDirectory(InvalidWorkingDirectoryException exception) {
        return errorResponse(HttpStatus.BAD_REQUEST, "INVALID_WORKING_DIRECTORY", exception.getMessage());
    }

    @ExceptionHandler(InvalidExecutionIdException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidExecutionId(InvalidExecutionIdException exception) {
        return errorResponse(HttpStatus.BAD_REQUEST, "INVALID_EXECUTION_ID", exception.getMessage());
    }

    @ExceptionHandler(GeminiExecutionNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleExecutionNotFound(GeminiExecutionNotFoundException exception) {
        return errorResponse(HttpStatus.NOT_FOUND, "EXECUTION_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(GeminiBatchNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleBatchNotFound(GeminiBatchNotFoundException exception) {
        return errorResponse(HttpStatus.NOT_FOUND, "BATCH_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(InvalidGeminiBatchRequestException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidBatchRequest(InvalidGeminiBatchRequestException exception) {
        return errorResponse(HttpStatus.BAD_REQUEST, "INVALID_BATCH_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(GeminiUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleGeminiUnavailable(GeminiUnavailableException exception) {
        return errorResponse(HttpStatus.SERVICE_UNAVAILABLE, "GEMINI_UNAVAILABLE", exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
        List<ApiValidationErrorResponse> validationErrors = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::toValidationError)
                .toList();

        return ResponseEntity.badRequest().body(
                new ApiErrorResponse(false, "VALIDATION_ERROR", "Request validation failed.", validationErrors)
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedJson(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().body(
                new ApiErrorResponse(false, "MALFORMED_REQUEST", "Malformed JSON request.", List.of())
        );
    }

    @ExceptionHandler(GeminiExecutionException.class)
    public ResponseEntity<ApiErrorResponse> handleExecutionFailure(GeminiExecutionException exception) {
        return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "GEMINI_EXECUTION_FAILED", "Unable to execute Gemini CLI.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception) {
        return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred.");
    }

    private ApiValidationErrorResponse toValidationError(FieldError fieldError) {
        return new ApiValidationErrorResponse(fieldError.getField(), fieldError.getDefaultMessage());
    }

    private ResponseEntity<ApiErrorResponse> errorResponse(HttpStatus status, String error, String message) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(false, error, message, List.of()));
    }
}
