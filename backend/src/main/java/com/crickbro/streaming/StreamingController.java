package com.crickbro.streaming;

import com.crickbro.streaming.StreamingMatchmakingService.FanSessionDto;
import com.crickbro.streaming.StreamingMatchmakingService.JoinMatchmakingRequest;
import com.crickbro.streaming.StreamingMatchmakingService.ModerationActionRequest;
import com.crickbro.streaming.StreamingMatchmakingService.SendFanMessageRequest;
import com.crickbro.streaming.StreamingMatchmakingService.StreamingHubResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/streaming")
@Tag(name = "Streaming & Fan Connect", description = "Live watch-along hub and anonymous fan matchmaking signaling")
public class StreamingController {

    private final StreamingMatchmakingService service;

    public StreamingController(StreamingMatchmakingService service) {
        this.service = service;
    }

    @GetMapping("/hub")
    public StreamingHubResponse getHub() {
        return service.getStreamingHub();
    }

    @PostMapping("/matchmaking/join")
    public FanSessionDto join(@Valid @RequestBody JoinMatchmakingRequest request) {
        return service.joinMatchmaking(request);
    }

    @GetMapping("/matchmaking/session/{sessionId}")
    public FanSessionDto getSession(@PathVariable String sessionId) {
        return service.getSession(sessionId);
    }

    @PostMapping("/matchmaking/session/{sessionId}/message")
    public FanSessionDto sendMessage(
            @PathVariable String sessionId,
            @Valid @RequestBody SendFanMessageRequest request
    ) {
        return service.sendMessage(sessionId, request);
    }

    @PostMapping("/matchmaking/session/{sessionId}/next")
    public FanSessionDto next(@PathVariable String sessionId) {
        return service.nextConnection(sessionId);
    }

    @PostMapping("/matchmaking/session/{sessionId}/leave")
    public FanSessionDto leave(@PathVariable String sessionId) {
        return service.leaveSession(sessionId);
    }

    @PostMapping("/matchmaking/report")
    public Map<String, String> report(@Valid @RequestBody ModerationActionRequest request) {
        return service.reportOrBlock(
                request.sessionId().trim(),
                "REPORT",
                request.reason() != null && !request.reason().isBlank() ? request.reason().trim() : "Abuse report",
                request.details() != null ? request.details().trim() : ""
        );
    }

    @PostMapping("/matchmaking/block")
    public Map<String, String> block(@Valid @RequestBody ModerationActionRequest request) {
        return service.reportOrBlock(
                request.sessionId().trim(),
                "BLOCKED",
                request.reason() != null && !request.reason().isBlank() ? request.reason().trim() : "Blocked peer",
                request.details() != null ? request.details().trim() : ""
        );
    }
}
