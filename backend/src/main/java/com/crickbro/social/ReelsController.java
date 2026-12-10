package com.crickbro.social;

import com.crickbro.api.PaginationHeaders;
import com.crickbro.social.ReelsService.CreateCommentRequest;
import com.crickbro.social.ReelsService.CreateReelRequest;
import com.crickbro.social.ReelsService.CreatorProfileDto;
import com.crickbro.social.ReelsService.ReelCommentDto;
import com.crickbro.social.ReelsService.ReelDto;
import com.crickbro.social.ReelsService.ReportReelRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api")
@Tag(name = "Reels", description = "Short-form cricket reels feed, comments, creator profiles, and moderation")
public class ReelsController {

    private final ReelsService reelsService;

    public ReelsController(ReelsService reelsService) {
        this.reelsService = reelsService;
    }

    @GetMapping("/reels")
    @Operation(summary = "List cricket reels by feed tab, category, and search query")
    public ResponseEntity<List<ReelDto>> listReels(
            @RequestParam(defaultValue = "for_you") String tab,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String clientId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(reelsService.listReels(tab, category, q, clientId, page, size));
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
    public ResponseEntity<List<ReelCommentDto>> listComments(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(reelsService.listComments(id, page, size));
    }

    @PostMapping("/reels/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ReelCommentDto addComment(@PathVariable UUID id, @Valid @RequestBody CreateCommentRequest request) {
        return reelsService.addComment(id, request);
    }

    @PostMapping("/reels/{id}/report")
    public Map<String, String> reportReel(
            @PathVariable UUID id,
            @Valid @RequestBody ReportReelRequest request
    ) {
        return reelsService.reportReel(id, request);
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
