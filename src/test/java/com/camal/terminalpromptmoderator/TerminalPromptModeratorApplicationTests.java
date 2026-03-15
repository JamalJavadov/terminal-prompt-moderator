package com.camal.terminalpromptmoderator;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.camal.terminalpromptmoderator.service.ExecutionDefaultsProperties;
import com.camal.terminalpromptmoderator.service.GeminiExecutionProperties;

@SpringBootTest
class TerminalPromptModeratorApplicationTests {

    @Autowired
    private ExecutionDefaultsProperties executionDefaultsProperties;

    @Autowired
    private GeminiExecutionProperties geminiExecutionProperties;

    @Test
    void contextLoads() {
    }

    @Test
    void defaultExecutionModelIsConfigured() {
        assertEquals("gemini-3-flash-preview", geminiExecutionProperties.getModel());
    }

    @Test
    void providerDefaultModelsAreConfigured() {
        assertEquals("gpt-5.4", executionDefaultsProperties.getCodexModel());
        assertEquals("gemini-3.1-pro-preview", executionDefaultsProperties.getGeminiModel());
    }
}
