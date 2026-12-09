package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;

import java.time.Instant;
import java.util.List;

public final class IntelligenceModels {

    private IntelligenceModels() {
    }

    public enum ConfidenceLevel {
        HIGH,
        MEDIUM,
        LOW
    }

    public record BowlerQuotaState(
            String name,
            int legalBallsBowled,
            String oversBowled,
            Integer maxOversAllowed,
            int legalBallsRemaining,
            String oversRemaining,
            int runsConceded,
            int wickets,
            double economy,
            double bowlingQualityScore,
            boolean currentlyMidOver
    ) {
    }

    public record BatterContext(
            String name,
            int runs,
            int ballsFaced,
            double strikeRate
    ) {
    }

    public record InningsProgressionPoint(
            String label,
            int overNumber,
            int runs,
            int wickets,
            int legalBalls
    ) {
    }

    public record MatchSituation(
            String matchId,
            String matchTitle,
            MatchFormat format,
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            int runs,
            int wickets,
            int legalBalls,
            Integer maxOvers,
            Integer target,
            Integer runsRequired,
            Double currentRunRate,
            Double requiredRunRate,
            boolean matchCompleted,
            String lastCompletedOverBowler,
            List<BowlerQuotaState> bowlers,
            List<BatterContext> currentBatters,
            List<InningsProgressionPoint> progressionHistory,
            String dataSource
    ) {
    }

    public record OverBowlerAssignment(
            int overNumber,
            String bowler,
            double probability
    ) {
    }

    public record BowlingAllocationOption(
            int rank,
            double probability,
            List<OverBowlerAssignment> assignments,
            String rationale
    ) {
    }

    public record KeyOverProjection(
            int overNumber,
            String projectedBowler,
            double bowlerProbability,
            double expectedRuns,
            double expectedWickets,
            double winProbabilitySwing,
            double impactScore,
            String opportunitySide,
            String rationale
    ) {
    }

    public record WinProbabilityTrendPoint(
            String label,
            int overNumber,
            int runs,
            int wickets,
            double battingWinProbability,
            double bowlingWinProbability
    ) {
    }

    public record TurningPoint(
            String overLabel,
            String description,
            double battingWinProbDelta
    ) {
    }

    public record WinProbabilityReport(
            double battingWinProbability,
            double bowlingWinProbability,
            Double drawProbability,
            double pressureIndex,
            List<WinProbabilityTrendPoint> trend,
            List<TurningPoint> turningPoints,
            String modelNote,
            String dataLimitations
    ) {
        public WinProbabilityReport(
                double battingWinProbability,
                double bowlingWinProbability,
                double pressureIndex,
                List<WinProbabilityTrendPoint> trend,
                List<TurningPoint> turningPoints,
                String modelNote
        ) {
            this(
                    battingWinProbability,
                    bowlingWinProbability,
                    null,
                    pressureIndex,
                    trend,
                    turningPoints,
                    modelNote,
                    "Baseline resource model; inspect Backtest Calibration panel for empirical Brier score and log loss."
            );
        }
    }

    public record TacticalIntelligenceReport(
            String matchId,
            String matchTitle,
            String dataSource,
            ConfidenceLevel confidence,
            String confidenceReason,
            WinProbabilityReport winProbability,
            List<BowlerQuotaState> bowlingQuotas,
            List<BowlingAllocationOption> predictedAllocations,
            KeyOverProjection keyOver,
            List<KeyOverProjection> remainingOverProjections,
            String tacticalExplanation,
            Instant generatedAt
    ) {
    }
}
