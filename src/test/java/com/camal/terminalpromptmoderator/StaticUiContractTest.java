package com.camal.terminalpromptmoderator;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class StaticUiContractTest {

    @Test
    void batchUiContainsWorkflowDashboardStructureAndDefaults() throws Exception {
        String html = new ClassPathResource("static/index.html")
                .getContentAsString(StandardCharsets.UTF_8);

        assertTrue(html.contains("Sequential Prompt Dashboard"));
        assertTrue(html.contains("Workflow Dashboard"));
        assertTrue(html.contains("id=\"summaryOverallStatus\""));
        assertTrue(html.contains("id=\"summaryTotalPrompts\""));
        assertTrue(html.contains("id=\"summaryCompletedCount\""));
        assertTrue(html.contains("id=\"summaryFailedCount\""));
        assertTrue(html.contains("id=\"summaryRunningPrompt\""));
        assertTrue(html.contains("id=\"runningSpotlight\""));
        assertTrue(html.contains("Ordered Prompt Timeline"));
        assertTrue(html.contains("Current Running Prompt"));
        assertTrue(html.contains("Exact Error"));
        assertTrue(html.contains("gpt-5.4"));
        assertTrue(html.contains("gemini-3.1-pro-preview"));
        assertTrue(html.contains("data-role=\"provider\""));
        assertTrue(html.contains("data-role=\"model\""));
        assertTrue(html.contains("id=\"pasteInput\""));
        assertTrue(html.contains("id=\"parse\""));
    }

    @Test
    void batchUiContainsParsingStatusAndExpansionLogic() throws Exception {
        String html = new ClassPathResource("static/index.html")
                .getContentAsString(StandardCharsets.UTF_8);

        assertTrue(html.contains("function parseStructuredBatchText(text)"));
        assertTrue(html.contains("function deriveBatchMetrics(overallStatus, itemResults)"));
        assertTrue(html.contains("function renderBatchDashboard(batchData)"));
        assertTrue(html.contains("function buildDraftItemResults(prompts)"));
        assertTrue(html.contains("expandedPromptOrders = new Set()"));
        assertTrue(html.contains("Duplicate ORDER values are not allowed."));
        assertTrue(html.contains("PROVIDER must be CODEX or GEMINI."));
        assertTrue(html.contains("PROMPT must not be blank."));
        assertTrue(html.contains("promptLines.join(\"\\n\")"));
        assertTrue(html.contains("applyProviderDefaultModel(row, false)"));
        assertTrue(html.contains("status-pill"));
        assertTrue(html.contains("data-action=\"toggle-details\""));
        assertTrue(html.contains("max-height: 24rem"));
        assertTrue(html.contains("No output captured yet."));
        assertTrue(html.contains("provider: providerInput.value"));
        assertTrue(html.contains("model: rawModel === \"\" ? null : rawModel"));
    }
}
