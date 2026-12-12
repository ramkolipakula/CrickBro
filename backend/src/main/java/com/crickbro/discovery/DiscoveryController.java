package com.crickbro.discovery;

import com.crickbro.discovery.DiscoveryService.NotificationItemDto;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.SearchResponseDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.discovery.DiscoveryService.UserPreferenceDto;
import com.crickbro.discovery.MatchPreviewService.MatchPreviewDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api")
@Tag(name = "Discovery & Preferences", description = "Search, player & team profiles, match preview, notifications, and persisted user settings")
public class DiscoveryController {

    private final DiscoveryService service;
    private final MatchPreviewService previewService;

    public DiscoveryController(DiscoveryService service, MatchPreviewService previewService) {
        this.service = service;
        this.previewService = previewService;
    }

    @GetMapping("/discovery/search")
    public SearchResponseDto search(@RequestParam(defaultValue = "") String q) {
        return service.search(q);
    }

    @GetMapping("/discovery/players/{name}")
    public PlayerProfileDto getPlayer(@PathVariable String name) {
        return service.getPlayerProfile(name);
    }

    @GetMapping("/discovery/teams/{name}")
    public TeamProfileDto getTeam(@PathVariable String name) {
        return service.getTeamProfile(name);
    }

    @GetMapping("/matches/{matchId}/preview")
    @Operation(summary = "Build empirical pre-match preview from public/canonical archive data")
    public MatchPreviewDto getLocalMatchPreview(@PathVariable UUID matchId) {
        return previewService.getLocalMatchPreview(matchId);
    }

    @GetMapping("/live-matches/{matchId}/preview")
    @Operation(summary = "Build empirical pre-match preview for a live/upcoming match")
    public MatchPreviewDto getLiveMatchPreview(
            @PathVariable @Size(max = 120, message = "matchId must not exceed 120 characters") String matchId,
            @RequestParam(required = false) @Size(max = 120, message = "teamA must not exceed 120 characters") String teamA,
            @RequestParam(required = false) @Size(max = 120, message = "teamB must not exceed 120 characters") String teamB,
            @RequestParam(required = false) @Size(max = 24, message = "format must not exceed 24 characters") String format,
            @RequestParam(required = false) @Size(max = 200, message = "venue must not exceed 200 characters") String venue
    ) {
        return previewService.getLiveMatchPreview(matchId, teamA, teamB, format, venue);
    }

    @GetMapping("/discovery/notifications")
    public List<NotificationItemDto> getNotifications() {
        return service.getNotifications();
    }

    @GetMapping("/preferences")
    public UserPreferenceDto getPreferences(@RequestParam(required = false) String clientId) {
        return service.getPreferences(clientId);
    }

    @PutMapping("/preferences")
    public UserPreferenceDto savePreferences(@Valid @RequestBody UserPreferenceDto request) {
        return service.savePreferences(request);
    }
}
