package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.IntelligenceModels.ConfidenceLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.List;

public final class HistoricalModels {

    private HistoricalModels() {
    }

    public record ScenarioQueryRequest(
            MatchFormat format,
            @Min(1) @Max(4) int inningsNumber,
            @Min(0) @Max(450) double oversRemaining,
            @Min(0) int score,
            Integer target,
            @Min(0) @Max(10) int wicketsRemaining,
            Double requiredRunRate,
            String excludeMatchId,
            @Min(1) @Max(20) Integer limit
    ) {
    }

    public record HistoricalScenarioMatch(
            String matchId,
            String teams,
            String venue,
            String matchDate,
            MatchFormat format,
            int inningsNumber,
            String similarSituation,
            int runsScoredInRemainingOvers,
            int wicketsLostInRemainingOvers,
            Boolean chasingTeamWon,
            String finalResult,
            double similarityScore,
            ConfidenceLevel confidence,
            String dataSource
    ) {
    }

    public record HistoricalScenarioSearchResponse(
            int archivedMatchesCount,
            int evaluatedSnapshotsCount,
            String message,
            List<HistoricalScenarioMatch> matches
    ) {
    }
}
