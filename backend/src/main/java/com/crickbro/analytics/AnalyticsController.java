package com.crickbro.analytics;

import com.crickbro.analytics.PartnershipAnalyticsService.ArchivePartnershipsReport;
import com.crickbro.analytics.PartnershipAnalyticsService.MatchPartnershipsReport;
import com.crickbro.analytics.PhaseAnalyticsService.PhaseAnalyticsReport;
import org.springframework.http.HttpHeaders;
import com.crickbro.historical.HistoricalRateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api")
@Tag(name = "Advanced Analytics", description = "Match phase splits and partnership analytics")
public class AnalyticsController {

    private final PhaseAnalyticsService phaseAnalyticsService;
    private final PartnershipAnalyticsService partnershipAnalyticsService;
    private final HistoricalRateLimiter rateLimiter;

    public AnalyticsController(
            PhaseAnalyticsService phaseAnalyticsService,
            PartnershipAnalyticsService partnershipAnalyticsService,
            HistoricalRateLimiter rateLimiter
    ) {
        this.phaseAnalyticsService = phaseAnalyticsService;
        this.partnershipAnalyticsService = partnershipAnalyticsService;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/analytics/phases")
    @Operation(summary = "Compute bounded archive match phase analytics")
    public PhaseAnalyticsReport getArchivePhaseAnalytics(
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 32) String season,
            @RequestParam(required = false) @Size(max = 120) String team,
            @RequestParam(required = false) @Size(max = 120) String player,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) Integer ppEndOver,
            @RequestParam(required = false) Integer middleEndOver,
            HttpServletRequest request
    ) {
        rateLimiter.checkBrowseAllowed(request.getRemoteAddr());
        return phaseAnalyticsService.analyzeArchive(
                format, season, team, player, fromDate, toDate, ppEndOver, middleEndOver
        );
    }

    @GetMapping("/matches/{matchId}/phases")
    @Operation(summary = "Compute phase analytics for a local or archived match")
    public PhaseAnalyticsReport getLocalMatchPhases(
            @PathVariable UUID matchId,
            @RequestParam(required = false) Integer ppEndOver,
            @RequestParam(required = false) Integer middleEndOver
    ) {
        return phaseAnalyticsService.analyzeLocalMatch(matchId, ppEndOver, middleEndOver);
    }

    @GetMapping("/live-matches/{matchId}/phases")
    @Operation(summary = "Compute phase analytics for a live provider match")
    public PhaseAnalyticsReport getLiveMatchPhases(
            @PathVariable @Size(max = 120) String matchId,
            @RequestParam(required = false) Integer ppEndOver,
            @RequestParam(required = false) Integer middleEndOver
    ) {
        return phaseAnalyticsService.analyzeLiveMatch(matchId, ppEndOver, middleEndOver);
    }

    @GetMapping("/matches/{matchId}/partnerships")
    @Operation(summary = "Reconstruct partnerships for a local or archived match")
    public MatchPartnershipsReport getLocalMatchPartnerships(@PathVariable UUID matchId) {
        return partnershipAnalyticsService.analyzeLocalMatch(matchId);
    }

    @GetMapping("/live-matches/{matchId}/partnerships")
    @Operation(summary = "Reconstruct partnerships for a live provider match")
    public MatchPartnershipsReport getLiveMatchPartnerships(@PathVariable @Size(max = 120) String matchId) {
        return partnershipAnalyticsService.analyzeLiveMatch(matchId);
    }

    @GetMapping("/analytics/partnerships")
    @Operation(summary = "Compute bounded archive partnership analytics")
    public ResponseEntity<ArchivePartnershipsReport> getArchivePartnerships(
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 32) String season,
            @RequestParam(required = false) @Size(max = 120) String team,
            @RequestParam(required = false) @Size(max = 120) String player,
            @RequestParam(required = false) Integer wicketNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        rateLimiter.checkBrowseAllowed(request.getRemoteAddr());
        ArchivePartnershipsReport report = partnershipAnalyticsService.analyzeArchive(
                format, season, team, player, wicketNumber, page, size
        );
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Page", String.valueOf(report.page()));
        headers.set("X-Size", String.valueOf(report.size()));
        headers.set("X-Total-Elements", String.valueOf(report.totalElements()));
        headers.set("X-Total-Pages", String.valueOf(report.totalPages()));
        return ResponseEntity.ok()
                .headers(headers)
                .body(report);
    }
}
