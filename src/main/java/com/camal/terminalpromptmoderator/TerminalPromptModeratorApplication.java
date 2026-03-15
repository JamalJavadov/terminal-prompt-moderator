package com.camal.terminalpromptmoderator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.camal.terminalpromptmoderator.service.ExecutionDefaultsProperties;
import com.camal.terminalpromptmoderator.service.GeminiExecutionProperties;
import com.camal.terminalpromptmoderator.service.TerminalSessionProperties;

@SpringBootApplication
@EnableConfigurationProperties({
        TerminalSessionProperties.class,
        GeminiExecutionProperties.class,
        ExecutionDefaultsProperties.class
})
public class TerminalPromptModeratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(TerminalPromptModeratorApplication.class, args);
    }
}
