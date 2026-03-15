package com.camal.terminalpromptmoderator.service;

import java.time.Duration;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "gemini.execution")
public class GeminiExecutionProperties {

    @NotBlank
    private String model = "gemini-3-flash-preview";

    @NotNull
    private Duration timeout = Duration.ofMinutes(15);

    @Min(1024)
    private int maxOutputBytes = 1_048_576;

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }

    public int getMaxOutputBytes() {
        return maxOutputBytes;
    }

    public void setMaxOutputBytes(int maxOutputBytes) {
        this.maxOutputBytes = maxOutputBytes;
    }

    @AssertTrue(message = "model must be an explicit Gemini 3 model")
    public boolean isModelValid() {
        if (model == null) {
            return false;
        }
        String normalizedModel = model.trim();
        return !normalizedModel.isEmpty()
                && normalizedModel.startsWith("gemini-3")
                && !normalizedModel.startsWith("auto-");
    }

    @AssertTrue(message = "timeout must be greater than 0")
    public boolean isTimeoutValid() {
        return timeout != null && !timeout.isNegative() && !timeout.isZero();
    }
}
