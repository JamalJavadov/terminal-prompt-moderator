package com.camal.terminalpromptmoderator.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

class GeminiExecutionPropertiesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void defaultModelIsGemini3FlashPreview() {
        GeminiExecutionProperties properties = new GeminiExecutionProperties();

        assertEquals("gemini-3-flash-preview", properties.getModel());
    }

    @Test
    void configuredModelOverrideWorks() {
        GeminiExecutionProperties properties = new GeminiExecutionProperties();
        properties.setModel("gemini-3.1-pro-preview");
        properties.setTimeout(Duration.ofMinutes(20));
        properties.setMaxOutputBytes(2_048);

        assertTrue(validator.validate(properties).isEmpty());
        assertEquals("gemini-3.1-pro-preview", properties.getModel());
    }

    @Test
    void autoGemini3IsRejected() {
        GeminiExecutionProperties properties = new GeminiExecutionProperties();
        properties.setModel("auto-gemini-3");

        assertTrue(
                validator.validate(properties).stream()
                        .anyMatch(violation -> "model must be an explicit Gemini 3 model".equals(violation.getMessage()))
        );
    }
}
