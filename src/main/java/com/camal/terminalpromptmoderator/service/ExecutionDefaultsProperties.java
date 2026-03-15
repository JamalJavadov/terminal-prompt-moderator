package com.camal.terminalpromptmoderator.service;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.execution.defaults")
public class ExecutionDefaultsProperties {

    @NotBlank
    private String codexModel = "gpt-5.4";

    @NotBlank
    private String geminiModel = "gemini-3.1-pro-preview";

    public String getCodexModel() {
        return codexModel;
    }

    public void setCodexModel(String codexModel) {
        this.codexModel = codexModel;
    }

    public String getGeminiModel() {
        return geminiModel;
    }

    public void setGeminiModel(String geminiModel) {
        this.geminiModel = geminiModel;
    }

    @AssertTrue(message = "codexModel must not be blank")
    public boolean isCodexModelValid() {
        return codexModel != null && !codexModel.trim().isEmpty();
    }

    @AssertTrue(message = "geminiModel must be an explicit Gemini 3 model")
    public boolean isGeminiModelValid() {
        if (geminiModel == null) {
            return false;
        }
        String normalizedModel = geminiModel.trim();
        return !normalizedModel.isEmpty()
                && normalizedModel.startsWith("gemini-3")
                && !normalizedModel.startsWith("auto-");
    }
}
