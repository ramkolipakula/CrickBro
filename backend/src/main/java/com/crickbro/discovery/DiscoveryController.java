package com.crickbro.discovery;

import com.crickbro.api.PaginationHeaders;
import com.crickbro.discovery.DiscoveryComparisonService.PlayerComparisonDto;
import com.crickbro.discovery.DiscoveryComparisonService.TeamComparisonDto;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.SearchResponseDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.discovery.DiscoveryService.UserPreferenceDto;
import com.crickbro.discovery.MatchPreviewService.MatchPreviewDto;
import com.crickbro.discovery.SeriesIntelligenceService.SeriesStandingsDto;
import com.crickbro.discovery.SeriesIntelligenceService.SeriesSummaryDto;
import com.crickbro.engagement.UserEngagementService;
import com.crickbro.engagement.UserEngagementService.MarkReadResultDto;
import com.crickbro.engagement.UserEngagementService.UserNotificationDto;
import com.crickbro.historical.HistoricalRateLimiter;
import com.crickbro.security.CurrentUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@Tag(name = "Discovery & Preferences", description = "Search, player & team profiles, comparisons, series hub, match preview, notifications, and persisted user settings")
public class DiscoveryController {

    private final DiscoveryService service;
    private final DiscoveryComparisonService comparisonService;
    private final SeriesIntelligenceService seriesIntelligenceService;
    private final MatchPreviewService previewService;
    private final HistoricalRateLimiter historicalRateLimiter;
    private final UserEngagementService engagementService;

    public DiscoveryController(
            DiscoveryService service,
            DiscoveryComparisonService comparisonService,
            SeriesIntelligenceService seriesIntelligenceService,
            MatchPreviewService previewService,
            HistoricalRateLimiter historicalRateLimiter
    ) {
        this(service, comparisonService, seriesIntelligenceService, previewService, historicalRateLimiter, null);
    }

    @Autowired
    public DiscoveryController(
            DiscoveryService service,
            DiscoveryComparisonService comparisonService,
            SeriesIntelligenceService seriesIntelligenceService,
            MatchPreviewService previewService,
            HistoricalRateLimiter historicalRateLimiter,
            UserEngagementService engagementService
    ) {
        this.service = service;
        this.comparisonService = comparisonService;
        this.seriesIntelligenceService = seriesIntelligenceService;
        this.previewService = previewService;
        this.historicalRateLimiter = historicalRateLimiter;
        this.engagementService = engagementService;
    }

    @GetMapping("/discovery/search")
    public SearchResponseDto search(@RequestParam(defaultValue = "") @Size(max = 120) String q) {
        return service.search(q);
    }

    @GetMapping("/discovery/players/{name}")
    @Operation(summary = "Get canonical public player career, format-wise, and season-wise intelligence")
    public PlayerProfileDto getPlayer(
            @PathVariable @NotBlank @Size(min = 1, max = 120) String name,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 64) String season,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return service.getPlayerProfile(name, format, season);
    }

    @GetMapping("/discovery/teams/{name}")
    @Operation(summary = "Get canonical public team performance, format/season splits, and top performers")
    public TeamProfileDto getTeam(
            @PathVariable @NotBlank @Size(min = 1, max = 120) String name,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 64) String season,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return service.getTeamProfile(name, format, season);
    }

    @GetMapping("/discovery/compare/players")
    @Operation(summary = "Compare two archived players side-by-side with optional format, season, and H2H matchup")
    public PlayerComparisonDto comparePlayers(
            @RequestParam @NotBlank @Size(max = 120) String playerA,
            @RequestParam @NotBlank @Size(max = 120) String playerB,
            @RequestParam(required = false, defaultValue = "ALL") @Size(max = 16) String mode,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 64) String season,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return comparisonService.comparePlayers(playerA, playerB, mode, format, season);
    }

    @GetMapping("/discovery/compare/teams")
    @Operation(summary = "Compare two archived teams with canonical head-to-head record and recent meetings")
    public TeamComparisonDto compareTeams(
            @RequestParam @NotBlank @Size(max = 120) String teamA,
            @RequestParam @NotBlank @Size(max = 120) String teamB,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 64) String season,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return comparisonService.compareTeams(teamA, teamB, format, season);
    }

    @GetMapping("/discovery/series")
    @Operation(summary = "List canonical public cricket series/competitions aggregated from V6 competitions, seasons, and matches")
    public ResponseEntity<List<SeriesSummaryDto>> listSeries(
            @RequestParam(required = false) @Size(max = 120) String q,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 64) String season,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return PaginationHeaders.ok(seriesIntelligenceService.listSeries(q, format, season, page, size));
    }

    @GetMapping("/discovery/series/{seriesId}/standings")
    @Operation(summary = "Get canonical series standings, ICC NRR, fixtures, and series leaders")
    public SeriesStandingsDto getSeriesStandings(
            @PathVariable UUID seriesId,
            @RequestParam(required = false) @Size(max = 64) String season,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return seriesIntelligenceService.getSeriesStandings(seriesId, season);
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
    public ResponseEntity<List<UserNotificationDto>> getNotifications(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(engagementService.listNotifications(page, size));
    }

    @PatchMapping("/discovery/notifications/read-all")
    public MarkReadResultDto markAllNotificationsRead() {
        return engagementService.markAllNotificationsRead();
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
