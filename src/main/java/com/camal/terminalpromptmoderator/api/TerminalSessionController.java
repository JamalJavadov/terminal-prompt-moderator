package com.camal.terminalpromptmoderator.api;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionCreateRequest;
import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionCreateResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiExecutionStatusResponse;
import com.camal.terminalpromptmoderator.service.TerminalSessionService;

@RestController
@RequestMapping("/api/gemini/executions")
public class TerminalSessionController {

    private final TerminalSessionService terminalSessionService;

    public TerminalSessionController(TerminalSessionService terminalSessionService) {
        this.terminalSessionService = terminalSessionService;
    }

    @PostMapping
    public GeminiExecutionCreateResponse createExecution(@Valid @RequestBody GeminiExecutionCreateRequest request) {
        return terminalSessionService.createExecution(request.workingDirectory(), request.prompt());
    }

    @GetMapping("/{executionId}")
    public GeminiExecutionStatusResponse getExecution(@PathVariable String executionId) {
        return terminalSessionService.getExecution(executionId);
    }
}
