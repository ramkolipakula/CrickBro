package com.crickbro.historical;

import com.crickbro.api.PaginationHeaders;
import com.crickbro.historical.HistoricalDatasetService.DatasetVersionSummary;
import com.crickbro.historical.HistoricalDatasetService.IngestionJobSummary;
import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalMatchQueryService.HistoricalMatchItemDto;
import com.crickbro.historical.HistoricalModels.HistoricalScenarioSearchResponse;
import com.crickbro.historical.HistoricalModels.ScenarioQueryRequest;
import com.crickbro.historical.HistoricalTacticalService.TacticalPrecedentsResponse;
import com.crickbro.historical.HistoricalTacticalService.TacticalSearchRequest;
import com.crickbro.historical.PlayerDirectoryService.PlayerCandidate;
import com.crickbro.historical.PlayerMatchupService.ArchiveFacets;
import com.crickbro.historical.PlayerMatchupService.PlayerMatchupReport;
import com.crickbro.security.CurrentUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api")
@Tag(name = "Historical Scenarios", description = "Feature-based similarity search, player identity, matchups, and tactical precedents across archived Cricsheet matches")
public class HistoricalController {

    private final HistoricalScenarioService historicalScenarioService;
    private final HistoricalIngestionService historicalIngestionService;
    private final HistoricalDatasetService historicalDatasetService;
    private final HistoricalMatchQueryService historicalMatchQueryService;
    private final HistoricalIngestionAuthorizationService authorizationService;
    private final HistoricalRateLimiter historicalRateLimiter;
    private final PlayerDirectoryService playerDirectoryService;
    private final PlayerMatchupService playerMatchupService;
    private final HistoricalTacticalService historicalTacticalService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private VenueAnalyticsService venueAnalyticsService;

    public HistoricalController(
            HistoricalScenarioService historicalScenarioService,
            HistoricalIngestionService historicalIngestionService,
            HistoricalDatasetService historicalDatasetService,
            HistoricalMatchQueryService historicalMatchQueryService,
            HistoricalIngestionAuthorizationService authorizationService,
            HistoricalRateLimiter historicalRateLimiter,
            PlayerDirectoryService playerDirectoryService,
            PlayerMatchupService playerMatchupService,
            HistoricalTacticalService historicalTacticalService
    ) {
        this.historicalScenarioService = historicalScenarioService;
        this.historicalIngestionService = historicalIngestionService;
        this.historicalDatasetService = historicalDatasetService;
        this.historicalMatchQueryService = historicalMatchQueryService;
        this.authorizationService = authorizationService;
        this.historicalRateLimiter = historicalRateLimiter;
        this.playerDirectoryService = playerDirectoryService;
        this.playerMatchupService = playerMatchupService;
        this.historicalTacticalService = historicalTacticalService;
    }

    @PostMapping(value = "/historical/import/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Batch import Cricsheet .json or .zip files with automatic SHA-256 duplicate skipping")
    public BatchImportResponse batchImport(
            @RequestParam("files") MultipartFile[] files,
            HttpServletRequest request
    ) throws IOException {
        UUID operatorId = authorizationService.requireAuthorizedOperator();
        historicalRateLimiter.checkImportAllowed(operatorId, request.getRemoteAddr());
        return historicalIngestionService.importFiles(files);
    }

    @GetMapping("/historical/datasets")
    @Operation(summary = "List ingested canonical archive dataset versions with coverage metadata")
    public ResponseEntity<List<DatasetVersionSummary>> listDatasets(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(historicalDatasetService.listDatasetVersions(page, size));
    }

    @GetMapping("/historical/ingestion-jobs")
    @Operation(summary = "List canonical archive ingestion job statuses (authorized operators)")
    public ResponseEntity<List<IngestionJobSummary>> listIngestionJobs(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        authorizationService.requireAuthorizedOperator();
        return PaginationHeaders.ok(historicalDatasetService.listIngestionJobs(page, size));
    }

    @GetMapping("/historical/ingestion-jobs/{jobId}")
    @Operation(summary = "Get single canonical archive ingestion job status by ID (authorized operators)")
    public IngestionJobSummary getIngestionJob(@PathVariable UUID jobId) {
        authorizationService.requireAuthorizedOperator();
        return historicalDatasetService.getIngestionJob(jobId);
    }

    @GetMapping("/historical/players")
    @Operation(summary = "Search canonical players and registered aliases in the historical archive")
    public ResponseEntity<List<PlayerCandidate>> searchPlayers(
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size
    ) {
        return PaginationHeaders.ok(playerDirectoryService.searchPlayers(q, page, size));
    }

    @GetMapping("/historical/facets")
    @Operation(summary = "List available formats, competitions, seasons, teams, venues, and date range in the canonical archive")
    public ArchiveFacets getArchiveFacets() {
        return playerMatchupService.getArchiveFacets();
    }

    @GetMapping("/historical/matches")
    @Operation(summary = "Browse canonical public historical matches with bounded SQL filters and pagination")
    public ResponseEntity<List<HistoricalMatchItemDto>> listHistoricalMatches(
            @RequestParam(required = false) @Size(max = 120) String q,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 120) String team,
            @RequestParam(required = false) @Size(max = 200) String venue,
            @RequestParam(required = false) @Size(max = 200) String competition,
            @RequestParam(required = false) @Size(max = 64) String season,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "false") boolean superOverOnly,
            @RequestParam(required = false) @Size(max = 32) String outcomeType,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return PaginationHeaders.ok(historicalMatchQueryService.searchMatches(
                q, format, team, venue, competition, season, fromDate, toDate, superOverOnly, outcomeType, page, size
        ));
    }

    @GetMapping("/historical/matchups")
    @Operation(summary = "Calculate batter-vs-bowler historical matchup statistics from archived Cricsheet deliveries")
    public PlayerMatchupReport analyzeMatchup(
            @RequestParam @jakarta.validation.constraints.NotBlank @Size(max = 120) String batter,
            @RequestParam @jakarta.validation.constraints.NotBlank @Size(max = 120) String bowler,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 200) String competition,
            @RequestParam(required = false) @Size(max = 64) String season,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(
                CurrentUserContext.currentUserId().orElse(null),
                request.getRemoteAddr()
        );
        return playerMatchupService.analyzeMatchup(batter, bowler, format, competition, season, fromDate, toDate);
    }

    @PostMapping("/historical/tactical-decisions/search")
    @Operation(summary = "Search evidence-based historical tactical decisions and outcomes in similar match situations")
    public TacticalPrecedentsResponse searchTacticalPrecedents(@Valid @RequestBody TacticalSearchRequest request) {
        return historicalTacticalService.searchPrecedents(request);
    }

    @GetMapping("/live-matches/{matchId}/tactical-precedents")
    @Operation(summary = "Find historical tactical precedents matching a live match situation")
    public TacticalPrecedentsResponse findTacticalPrecedentsForLiveMatch(@PathVariable String matchId) {
        return historicalTacticalService.findPrecedentsForLiveMatch(matchId);
    }

    @GetMapping("/matches/{matchId}/tactical-precedents")
    @Operation(summary = "Find historical tactical precedents matching a local/replayed match situation")
    public TacticalPrecedentsResponse findTacticalPrecedentsForLocalMatch(@PathVariable UUID matchId) {
        return historicalTacticalService.findPrecedentsForLocalMatch(matchId);
    }

    @PostMapping("/historical/scenarios/search")
    @Operation(summary = "Search archived matches for similar cricket match situations")
    public HistoricalScenarioSearchResponse searchScenarios(@Valid @RequestBody ScenarioQueryRequest request) {
        return historicalScenarioService.search(request);
    }

    @GetMapping("/live-matches/{matchId}/similar-matches")
    @Operation(summary = "Find historical matches with a similar situation to a live match")
    public HistoricalScenarioSearchResponse findSimilarForLiveMatch(@PathVariable String matchId) {
        return historicalScenarioService.findSimilarForLiveMatch(matchId);
    }

    @GetMapping("/matches/{matchId}/similar-matches")
    @Operation(summary = "Find historical matches with a similar situation to a local/replayed match")
    public HistoricalScenarioSearchResponse findSimilarForLocalMatch(@PathVariable UUID matchId) {
        return historicalScenarioService.findSimilarForLocalMatch(matchId);
    }

    @GetMapping("/historical/venues")
    @Operation(summary = "List canonical venues with archived public match counts")
    public ResponseEntity<VenueAnalyticsService.VenueDirectoryPage> listVenues(
            @RequestParam(required = false) @Size(max = 120) String q,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(request.getRemoteAddr());
        VenueAnalyticsService.VenueDirectoryPage res = venueAnalyticsService != null
                ? venueAnalyticsService.listVenues(q, format, page, size)
                : new VenueAnalyticsService.VenueDirectoryPage(List.of(), 0, 20, 0L, 0);
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-Page", String.valueOf(res.page()));
        headers.set("X-Size", String.valueOf(res.size()));
        headers.set("X-Total-Elements", String.valueOf(res.totalElements()));
        headers.set("X-Total-Pages", String.valueOf(res.totalPages()));
        return ResponseEntity.ok().headers(headers).body(res);
    }

    @GetMapping("/historical/venues/{venueKey}/analytics")
    @Operation(summary = "Get exact-identity venue intelligence and scoring trends")
    public VenueAnalyticsService.VenueAnalyticsReport getVenueAnalytics(
            @PathVariable @jakarta.validation.constraints.NotBlank @Size(max = 200) String venueKey,
            @RequestParam(required = false) @Size(max = 16) String format,
            @RequestParam(required = false) @Size(max = 32) String season,
            @RequestParam(defaultValue = "10") int matchLimit,
            HttpServletRequest request
    ) {
        historicalRateLimiter.checkBrowseAllowed(request.getRemoteAddr());
        if (venueAnalyticsService == null) {
            throw new IllegalStateException("VenueAnalyticsService unavailable");
        }
        return venueAnalyticsService.getVenueAnalytics(venueKey, format, season, matchLimit);
    }
}
