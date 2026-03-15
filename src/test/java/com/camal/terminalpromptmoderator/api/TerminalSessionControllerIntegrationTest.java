package com.camal.terminalpromptmoderator.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.camal.terminalpromptmoderator.TestProcess;
import com.camal.terminalpromptmoderator.service.ProcessCommandExecutor;
import com.camal.terminalpromptmoderator.support.GeminiUnavailableException;

@SpringBootTest(properties = "gemini.execution.timeout=250ms")
@AutoConfigureMockMvc
class TerminalSessionControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ProcessCommandExecutor processCommandExecutor;

    @BeforeEach
    void setUp() {
        reset(processCommandExecutor);
    }

    @Test
    void postCreatesExecutionSuccessfullyForValidInput() throws Exception {
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            mockMvc.perform(post("/api/gemini/executions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "workingDirectory": "%s",
                                      "prompt": "Inspect this project"
                                    }
                                    """.formatted(System.getProperty("user.dir"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.executionId").isString())
                    .andExpect(jsonPath("$.status").value("RUNNING"))
                    .andExpect(jsonPath("$.workingDirectory").value(Path.of(System.getProperty("user.dir")).toRealPath().toString()))
                    .andExpect(jsonPath("$.error").value(nullValue()));

            verify(processCommandExecutor).start(
                    eq(Path.of(System.getProperty("user.dir")).toRealPath()),
                    argThat(command -> command.equals(List.of(
                            "gemini",
                            "--model",
                            "gemini-3-flash-preview",
                            "-p",
                            "Inspect this project",
                            "--output-format",
                            "json",
                            "--approval-mode=yolo"
                    )))
            );
        } finally {
            process.finish(0);
        }
    }

    @Test
    void missingDirectoryReturnsBadRequest() throws Exception {
        String missingDirectory = Path.of("/tmp", "terminal-prompt-moderator-missing-" + UUID.randomUUID()).toString();

        mockMvc.perform(post("/api/gemini/executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompt": "Inspect this project"
                                }
                                """.formatted(missingDirectory)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("INVALID_WORKING_DIRECTORY"))
                .andExpect(jsonPath("$.message").value("Working directory does not exist."))
                .andExpect(jsonPath("$.validationErrors", hasSize(0)));
    }

    @Test
    void blankPromptReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/gemini/executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompt": " "
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Request validation failed."))
                .andExpect(jsonPath("$.validationErrors", hasSize(1)))
                .andExpect(jsonPath("$.validationErrors[0].field").value("prompt"))
                .andExpect(jsonPath("$.validationErrors[0].message").value("prompt must not be blank"));
    }

    @Test
    void getReturnsNotFoundForUnknownExecutionId() throws Exception {
        mockMvc.perform(get("/api/gemini/executions/{executionId}", "95d39ed3-1325-4d37-ae4d-57d26f1ea321"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("EXECUTION_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Execution was not found."))
                .andExpect(jsonPath("$.validationErrors", hasSize(0)));
    }

    @Test
    void geminiUnavailableIsHandledWithControlledError() throws Exception {
        when(processCommandExecutor.start(any(), any()))
                .thenThrow(new GeminiUnavailableException("Gemini CLI is unavailable."));

        mockMvc.perform(post("/api/gemini/executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompt": "Inspect this project"
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("GEMINI_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Gemini CLI is unavailable."))
                .andExpect(jsonPath("$.validationErrors", hasSize(0)));
    }

    @Test
    void getReturnsRunningExecutionDataCorrectly() throws Exception {
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            String executionId = createExecution("Summarize this project");
            process.writeStdout("{\"response\":\"Partial output");

            waitForCondition(() -> getExecutionOutput(executionId).contains("Partial output"));

            mockMvc.perform(get("/api/gemini/executions/{executionId}", executionId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.executionId").value(executionId))
                    .andExpect(jsonPath("$.status").value("RUNNING"))
                    .andExpect(jsonPath("$.model").value("gemini-3-flash-preview"))
                    .andExpect(jsonPath("$.createdAt").isString())
                    .andExpect(jsonPath("$.startedAt").isString())
                    .andExpect(jsonPath("$.finishedAt").value(nullValue()))
                    .andExpect(jsonPath("$.lastUpdatedAt").isString())
                    .andExpect(jsonPath("$.output").value("{\"response\":\"Partial output"))
                    .andExpect(jsonPath("$.timedOut").value(false))
                    .andExpect(jsonPath("$.truncated").value(false))
                    .andExpect(jsonPath("$.exitCode").value(nullValue()))
                    .andExpect(jsonPath("$.errorCode").value(nullValue()))
                    .andExpect(jsonPath("$.errorMessage").value(nullValue()));
        } finally {
            process.finish(0);
        }
    }

    @Test
    void getReturnsCompletedExecutionDataCorrectly() throws Exception {
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            String executionId = createExecution("Summarize this project");
            String fullStdout = """
                    {
                      "response": "Completed output"
                    }
                    """;
            process.writeStdout(fullStdout);
            process.finish(0);

            waitForCondition(() -> "SUCCEEDED".equals(getExecutionStatus(executionId)));

            mockMvc.perform(get("/api/gemini/executions/{executionId}", executionId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.executionId").value(executionId))
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.model").value("gemini-3-flash-preview"))
                    .andExpect(jsonPath("$.createdAt").isString())
                    .andExpect(jsonPath("$.startedAt").isString())
                    .andExpect(jsonPath("$.finishedAt").isString())
                    .andExpect(jsonPath("$.lastUpdatedAt").isString())
                    .andExpect(jsonPath("$.output").value(fullStdout))
                    .andExpect(jsonPath("$.timedOut").value(false))
                    .andExpect(jsonPath("$.truncated").value(false))
                    .andExpect(jsonPath("$.exitCode").value(0))
                    .andExpect(jsonPath("$.errorCode").value(nullValue()))
                    .andExpect(jsonPath("$.errorMessage").value(nullValue()));
        } finally {
            if (process.isAlive()) {
                process.finish(0);
            }
        }
    }

    @Test
    void getReturnsFailedExecutionDataCorrectlyForAuthFailure() throws Exception {
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            String executionId = createExecution("Summarize this project");
            process.writeStdout("Please set an Auth method before running Gemini CLI.");
            process.finish(1);

            waitForCondition(() -> "FAILED".equals(getExecutionStatus(executionId)));

            mockMvc.perform(get("/api/gemini/executions/{executionId}", executionId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.executionId").value(executionId))
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andExpect(jsonPath("$.model").value("gemini-3-flash-preview"))
                    .andExpect(jsonPath("$.createdAt").isString())
                    .andExpect(jsonPath("$.startedAt").isString())
                    .andExpect(jsonPath("$.finishedAt").isString())
                    .andExpect(jsonPath("$.lastUpdatedAt").isString())
                    .andExpect(jsonPath("$.output", containsString("Please set an Auth method before running Gemini CLI.")))
                    .andExpect(jsonPath("$.timedOut").value(false))
                    .andExpect(jsonPath("$.truncated").value(false))
                    .andExpect(jsonPath("$.exitCode").value(1))
                    .andExpect(jsonPath("$.errorCode").value("GEMINI_EXECUTION_FAILED"))
                    .andExpect(jsonPath("$.errorMessage").value("Gemini CLI execution failed."));
        } finally {
            if (process.isAlive()) {
                process.finish(1);
            }
        }
    }

    @Test
    void getReturnsSucceededExecutionDataCorrectlyForNonJsonStdout() throws Exception {
        TestProcess process = new TestProcess();
        when(processCommandExecutor.start(any(), any())).thenReturn(process);

        try {
            String executionId = createExecution("Summarize this project");
            process.writeStdout("not-json");
            process.finish(0);

            waitForCondition(() -> "SUCCEEDED".equals(getExecutionStatus(executionId)));

            mockMvc.perform(get("/api/gemini/executions/{executionId}", executionId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.executionId").value(executionId))
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.model").value("gemini-3-flash-preview"))
                    .andExpect(jsonPath("$.createdAt").isString())
                    .andExpect(jsonPath("$.startedAt").isString())
                    .andExpect(jsonPath("$.finishedAt").isString())
                    .andExpect(jsonPath("$.lastUpdatedAt").isString())
                    .andExpect(jsonPath("$.output").value("not-json"))
                    .andExpect(jsonPath("$.timedOut").value(false))
                    .andExpect(jsonPath("$.truncated").value(false))
                    .andExpect(jsonPath("$.exitCode").value(0))
                    .andExpect(jsonPath("$.errorCode").value(nullValue()))
                    .andExpect(jsonPath("$.errorMessage").value(nullValue()));
        } finally {
            if (process.isAlive()) {
                process.finish(0);
            }
        }
    }

    @Test
    void unifiedErrorResponseFormatRemainsConsistent() throws Exception {
        mockMvc.perform(post("/api/gemini/executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompt": ""
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Request validation failed."))
                .andExpect(jsonPath("$.validationErrors", hasSize(1)))
                .andExpect(jsonPath("$.validationErrors[0].field").value("prompt"))
                .andExpect(jsonPath("$.validationErrors[0].message").value("prompt must not be blank"));
    }

    private String createExecution(String prompt) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/gemini/executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompt": "%s"
                                }
                                """.formatted(System.getProperty("user.dir"), prompt)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("executionId").asText();
    }

    private String getExecutionOutput(String executionId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/gemini/executions/{executionId}", executionId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("output").asText();
    }

    private String getExecutionStatus(String executionId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/gemini/executions/{executionId}", executionId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("status").asText();
    }

    private void waitForCondition(Condition condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.matches()) {
                return;
            }
            Thread.sleep(10);
        }
    }

    @FunctionalInterface
    private interface Condition {
        boolean matches() throws Exception;
    }
}
