package com.crickbro.social;

import com.crickbro.social.ReelsService.CreateCommentRequest;
import com.crickbro.social.ReelsService.CreateReelRequest;
import com.crickbro.social.ReelsService.CreatorProfileDto;
import com.crickbro.social.ReelsService.ReelCommentDto;
import com.crickbro.social.ReelsService.ReelDto;
import com.crickbro.streaming.FanConnectReportEntity;
import com.crickbro.streaming.FanConnectReportRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Reels", description = "Short-form cricket reels feed, comments, creator profiles, and moderation")
public class ReelsController {

    private final ReelsService reelsService;
    private final FanConnectReportRepository reportRepository;

    public ReelsController(ReelsService reelsService, FanConnectReportRepository reportRepository) {
        this.reelsService = reelsService;
        this.reportRepository = reportRepository;
    }

    @GetMapping("/reels")
    @Operation(summary = "List cricket reels by feed tab, category, and search query")
    public List<ReelDto> listReels(
            @RequestParam(defaultValue = "for_you") String tab,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String clientId
    ) {
        return reelsService.listReels(tab, category, q, clientId);
    }

    @PostMapping("/reels")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload/publish a cricket reel entry")
    public ReelDto createReel(
            @Valid @RequestBody CreateReelRequest request,
            @RequestParam(required = false) String clientId
    ) {
        return reelsService.createReel(request, clientId);
    }

    @PostMapping("/reels/{id}/like")
    public ReelDto toggleLike(@PathVariable UUID id, @RequestParam(required = false) String clientId) {
        return reelsService.toggleLike(id, clientId);
    }

    @PostMapping("/reels/{id}/save")
    public ReelDto toggleSave(@PathVariable UUID id, @RequestParam(required = false) String clientId) {
        return reelsService.toggleSave(id, clientId);
    }

    @PostMapping("/reels/{id}/share")
    public ReelDto share(@PathVariable UUID id, @RequestParam(required = false) String clientId) {
        return reelsService.incrementShare(id, clientId);
    }

    @GetMapping("/reels/{id}/comments")
    public List<ReelCommentDto> listComments(@PathVariable UUID id) {
        return reelsService.listComments(id);
    }

    @PostMapping("/reels/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ReelCommentDto addComment(@PathVariable UUID id, @Valid @RequestBody CreateCommentRequest request) {
        return reelsService.addComment(id, request);
    }

    @PostMapping("/reels/{id}/report")
    public Map<String, String> reportReel(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        String reason = body.getOrDefault("reason", "Inappropriate content");
        String details = body.getOrDefault("details", "");
        reportRepository.save(new FanConnectReportEntity(
                UUID.randomUUID(), "reel:" + id, "REEL_REPORT", reason, details, null, Instant.now()));
        return Map.of("status", "REPORTED");
    }

    @GetMapping("/creators/{handle}")
    public CreatorProfileDto getCreator(@PathVariable String handle, @RequestParam(required = false) String clientId) {
        return reelsService.getCreatorProfile(handle, clientId);
    }

    @PostMapping("/creators/{handle}/follow")
    public CreatorProfileDto toggleFollow(@PathVariable String handle, @RequestParam(required = false) String clientId) {
        return reelsService.toggleFollowCreator(handle, clientId);
    }
}
