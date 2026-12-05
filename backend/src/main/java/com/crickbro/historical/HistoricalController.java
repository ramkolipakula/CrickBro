package com.crickbro.historical;

import com.crickbro.historical.HistoricalModels.HistoricalScenarioSearchResponse;
import com.crickbro.historical.HistoricalModels.ScenarioQueryRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Historical Scenarios", description = "Feature-based similarity search across archived Cricsheet and completed matches")
public class HistoricalController {

    private final HistoricalScenarioService historicalScenarioService;

    public HistoricalController(HistoricalScenarioService historicalScenarioService) {
        this.historicalScenarioService = historicalScenarioService;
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
