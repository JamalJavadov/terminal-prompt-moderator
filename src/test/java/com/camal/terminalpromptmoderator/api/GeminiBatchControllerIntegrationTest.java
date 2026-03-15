package com.camal.terminalpromptmoderator.api;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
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

import com.camal.terminalpromptmoderator.service.ProcessCommandExecutor;
import com.camal.terminalpromptmoderator.service.ProcessCommandExecutor.ProcessExecutionResult;

@SpringBootTest(properties = "gemini.execution.max-output-bytes=65536")
@AutoConfigureMockMvc
class GeminiBatchControllerIntegrationTest {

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
    void postCreatesBatchAndGetReturnsOrderedItemResults() throws Exception {
        when(processCommandExecutor.execute(any(), any(), any(), eq(65_536)))
                .thenAnswer(invocation -> {
                    List<String> command = invocation.getArgument(1);
                    if ("gemini".equals(command.get(0))) {
                        assertTrue(command.contains("--model"));
                        assertEquals("gemini-3.1-pro-preview", command.get(2));
                    }
                    if ("codex".equals(command.get(0))) {
                        assertEquals(List.of(
                                "codex",
                                "exec",
                                "--model",
                                "gpt-5.4",
                                "--full-auto",
                                "--skip-git-repo-check",
                                "first task"
                        ), command);
                    }
                    String prompt = command.contains("-p")
                            ? command.get(command.indexOf("-p") + 1)
                            : command.get(command.size() - 1);
                    return new ProcessExecutionResult(0, prompt + " output", false, false);
                });

        String batchId = createBatch("""
                {
                  "workingDirectory": "%s",
                  "prompts": [
                    { "order": 2, "provider": "GEMINI", "prompt": "second task" },
                    { "order": 1, "provider": "CODEX", "prompt": "first task" }
                  ]
                }
                """.formatted(System.getProperty("user.dir")));

        waitForCondition(() -> "SUCCEEDED".equals(getBatchStatus(batchId)));

        mockMvc.perform(get("/api/gemini/batches/{batchId}", batchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.batchId").value(batchId))
                .andExpect(jsonPath("$.overallStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.workingDirectory").value(Path.of(System.getProperty("user.dir")).toRealPath().toString()))
                .andExpect(jsonPath("$.itemResults", hasSize(2)))
                .andExpect(jsonPath("$.itemResults[0].order").value(1))
                .andExpect(jsonPath("$.itemResults[0].provider").value("CODEX"))
                .andExpect(jsonPath("$.itemResults[0].model").value("gpt-5.4"))
                .andExpect(jsonPath("$.itemResults[0].prompt").value("first task"))
                .andExpect(jsonPath("$.itemResults[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.itemResults[0].output").value("first task output"))
                .andExpect(jsonPath("$.itemResults[0].exitCode").value(0))
                .andExpect(jsonPath("$.itemResults[0].timedOut").value(false))
                .andExpect(jsonPath("$.itemResults[0].truncated").value(false))
                .andExpect(jsonPath("$.itemResults[0].errorCode").value(nullValue()))
                .andExpect(jsonPath("$.itemResults[0].errorMessage").value(nullValue()))
                .andExpect(jsonPath("$.itemResults[1].order").value(2))
                .andExpect(jsonPath("$.itemResults[1].provider").value("GEMINI"))
                .andExpect(jsonPath("$.itemResults[1].model").value("gemini-3.1-pro-preview"))
                .andExpect(jsonPath("$.itemResults[1].prompt").value("second task"))
                .andExpect(jsonPath("$.itemResults[1].status").value("SUCCEEDED"));
    }

    @Test
    void emptyPromptsListReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/gemini/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompts": []
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors", hasSize(1)))
                .andExpect(jsonPath("$.validationErrors[0].message").value("prompts must not be empty"));
    }

    @Test
    void missingProviderReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/gemini/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompts": [
                                    { "order": 1, "prompt": "first task" }
                                  ]
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors", hasSize(1)))
                .andExpect(jsonPath("$.validationErrors[0].field").value("prompts[0].provider"))
                .andExpect(jsonPath("$.validationErrors[0].message").value("provider must not be null"));
    }

    @Test
    void duplicateOrderReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/gemini/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompts": [
                                    { "order": 1, "provider": "GEMINI", "prompt": "first task" },
                                    { "order": 1, "provider": "CODEX", "prompt": "second task" }
                                  ]
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("INVALID_BATCH_REQUEST"))
                .andExpect(jsonPath("$.message").value("Duplicate prompt order values are not allowed."))
                .andExpect(jsonPath("$.validationErrors", hasSize(0)));
    }

    @Test
    void blankPromptReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/gemini/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompts": [
                                    { "order": 1, "provider": "CODEX", "prompt": " " }
                                  ]
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors", hasSize(1)))
                .andExpect(jsonPath("$.validationErrors[0].message").value("prompt must not be blank"));
    }

    @Test
    void blankModelReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/gemini/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workingDirectory": "%s",
                                  "prompts": [
                                    { "order": 1, "provider": "CODEX", "model": " ", "prompt": "first task" }
                                  ]
                                }
                                """.formatted(System.getProperty("user.dir"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors", hasSize(1)))
                .andExpect(jsonPath("$.validationErrors[0].message").value("model must not be blank"));
    }

    @Test
    void unknownBatchIdReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/gemini/batches/{batchId}", "95d39ed3-1325-4d37-ae4d-57d26f1ea321"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("BATCH_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Batch was not found."))
                .andExpect(jsonPath("$.validationErrors", hasSize(0)));
    }

    private String createBatch(String requestBody) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/gemini/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.overallStatus").value("RUNNING"))
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("batchId").asText();
    }

    private String getBatchStatus(String batchId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/gemini/batches/{batchId}", batchId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("overallStatus").asText();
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
