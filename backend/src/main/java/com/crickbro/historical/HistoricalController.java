package com.crickbro.historical;

import com.crickbro.api.PaginationHeaders;
import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalModels.HistoricalScenarioSearchResponse;
import com.crickbro.historical.HistoricalModels.ScenarioQueryRequest;
import com.crickbro.historical.HistoricalTacticalService.TacticalPrecedentsResponse;
import com.crickbro.historical.HistoricalTacticalService.TacticalSearchRequest;
import com.crickbro.historical.PlayerDirectoryService.PlayerCandidate;
import com.crickbro.historical.PlayerMatchupService.ArchiveFacets;
import com.crickbro.historical.PlayerMatchupService.PlayerMatchupReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
    private final PlayerDirectoryService playerDirectoryService;
    private final PlayerMatchupService playerMatchupService;
    private final HistoricalTacticalService historicalTacticalService;

    public HistoricalController(
            HistoricalScenarioService historicalScenarioService,
            HistoricalIngestionService historicalIngestionService,
            PlayerDirectoryService playerDirectoryService,
            PlayerMatchupService playerMatchupService,
            HistoricalTacticalService historicalTacticalService
    ) {
        this.historicalScenarioService = historicalScenarioService;
        this.historicalIngestionService = historicalIngestionService;
        this.playerDirectoryService = playerDirectoryService;
        this.playerMatchupService = playerMatchupService;
        this.historicalTacticalService = historicalTacticalService;
    }

    @PostMapping(value = "/historical/import/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Batch import Cricsheet .json or .zip files with automatic SHA-256 duplicate skipping")
    public BatchImportResponse batchImport(@RequestParam("files") MultipartFile[] files) throws IOException {
        return historicalIngestionService.importFiles(files);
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
    @Operation(summary = "List available formats, competitions, seasons, and date range in the canonical archive")
    public ArchiveFacets getArchiveFacets() {
        return playerMatchupService.getArchiveFacets();
    }

    @GetMapping("/historical/matchups")
    @Operation(summary = "Calculate batter-vs-bowler historical matchup statistics from archived Cricsheet deliveries")
    public PlayerMatchupReport analyzeMatchup(
            @RequestParam String batter,
            @RequestParam String bowler,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) String competition,
            @RequestParam(required = false) String season,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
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
}
