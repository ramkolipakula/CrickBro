package com.crickbro.ai;

import com.crickbro.ai.AiCompanionService.AiChatRequest;
import com.crickbro.ai.AiCompanionService.AiChatResponseDto;
import com.crickbro.ai.AiCompanionService.AiConversationDetailDto;
import com.crickbro.ai.AiCompanionService.AiConversationSummaryDto;
import com.crickbro.ai.AiCompanionService.CreateConversationRequest;
import com.crickbro.api.PaginationHeaders;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/ai")
@Tag(name = "AI Companion", description = "Grounded CrickBro cricket intelligence chat & conversation history")
public class AiCompanionController {

    private final AiCompanionService service;

    public AiCompanionController(AiCompanionService service) {
        this.service = service;
    }

    @GetMapping("/conversations")
    public ResponseEntity<List<AiConversationSummaryDto>> listConversations(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(service.listConversations(page, size));
    }

    @PostMapping("/conversations")
    public AiConversationDetailDto createConversation(@Valid @RequestBody CreateConversationRequest request) {
        return service.createConversation(request);
    }

    @GetMapping("/conversations/{id}")
    public AiConversationDetailDto getConversation(@PathVariable UUID id) {
        return service.getConversation(id);
    }

    @PostMapping("/chat")
    public AiChatResponseDto chat(@Valid @RequestBody AiChatRequest request) {
        return service.chat(request);
    }
}
