package com.camal.terminalpromptmoderator.api;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.camal.terminalpromptmoderator.api.dto.GeminiBatchCreateRequest;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchCreateResponse;
import com.camal.terminalpromptmoderator.api.dto.GeminiBatchStatusResponse;
import com.camal.terminalpromptmoderator.service.GeminiBatchService;

@RestController
@RequestMapping("/api/gemini/batches")
public class GeminiBatchController {

    private final GeminiBatchService geminiBatchService;

    public GeminiBatchController(GeminiBatchService geminiBatchService) {
        this.geminiBatchService = geminiBatchService;
    }

    @PostMapping
    public GeminiBatchCreateResponse createBatch(@Valid @RequestBody GeminiBatchCreateRequest request) {
        return geminiBatchService.createBatch(request.workingDirectory(), request.prompts());
    }

    @GetMapping("/{batchId}")
    public GeminiBatchStatusResponse getBatch(@PathVariable String batchId) {
        return geminiBatchService.getBatch(batchId);
    }
}
