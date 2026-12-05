package com.crickbro.intelligence;

import com.crickbro.intelligence.BowlingAllocationPredictor.AllocationPredictionResult;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.KeyOverProjection;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Estimates expected runs, wickets, win-probability swing, and tactical impact
 * for every remaining over without hardcoding a fixed over number.
 */
@Component
public class KeyOverAnalyzer {

    private final WinProbabilityService winProbabilityService;

    public KeyOverAnalyzer(WinProbabilityService winProbabilityService) {
        this.winProbabilityService = winProbabilityService;
    }

    public KeyOverAnalysisResult analyze(MatchSituation situation, AllocationPredictionResult allocation) {
        Map<Integer, Map<String, Double>> perOver = allocation.perOverBowlerProbabilities();
        if (perOver.isEmpty() || situation.matchCompleted()) {
            return new KeyOverAnalysisResult(null, List.of(), "No remaining overs to analyze.");
        }

        Map<String, BowlerQuotaState> bowlersByName = situation.bowlers().stream()
                .collect(Collectors.toMap(BowlerQuotaState::name, b -> b, (a, b) -> a));

        double avgBatterSr = situation.currentBatters().isEmpty()
                ? 130.0
                : situation.currentBatters().stream()
                .mapToDouble(BatterContext::strikeRate)
                .average()
                .orElse(130.0);
        double battingAggressionFactor = Math.min(1.22, Math.max(0.82, avgBatterSr / 135.0));

        List<KeyOverProjection> projections = new ArrayList<>();
        int cumulativeAddedBalls = 0;

        for (Map.Entry<Integer, Map<String, Double>> entry : perOver.entrySet()) {
            int overNum = entry.getKey();
            Map<String, Double> dist = entry.getValue();

            String topBowler = dist.entrySet().iterator().next().getKey();
            double topProb = dist.entrySet().iterator().next().getValue();

            double weightedEco = 0.0;
            double weightedWicketProb = 0.0;
            double totalWeight = 0.0;

            for (Map.Entry<String, Double> bwEntry : dist.entrySet()) {
                double w = bwEntry.getValue() / 100.0;
                BowlerQuotaState bw = bowlersByName.get(bwEntry.getKey());
                double eco = (bw != null && bw.legalBallsBowled() > 0 && bw.economy() > 0) ? bw.economy() : 8.8;
                double wktPerOver = (bw != null && bw.legalBallsBowled() > 0)
                        ? Math.min(0.65, (bw.wickets() * 6.0) / bw.legalBallsBowled())
                        : 0.22;
                weightedEco += w * eco;
                weightedWicketProb += w * wktPerOver;
                totalWeight += w;
            }
            if (totalWeight > 0) {
                weightedEco /= totalWeight;
                weightedWicketProb /= totalWeight;
            }

            boolean isDeathPhase = situation.maxOvers() >= 10 && overNum >= Math.max(1, situation.maxOvers() - 4);
            double phaseMultiplier = isDeathPhase ? 1.12 : 1.0;
            double expectedRuns = round1(Math.max(4.0, Math.min(18.0, weightedEco * phaseMultiplier * battingAggressionFactor)));
            double expectedWickets = round2(Math.min(0.85, weightedWicketProb * (isDeathPhase ? 1.15 : 1.0)));

            // Simulate win-probability sensitivity of this over
            int simBallsAfterOver = Math.min(situation.maxOvers() * 6, situation.legalBalls() + cumulativeAddedBalls + 6);
            double highCase = winProbabilityService.computeWinProbability(
                    situation.format(), situation.inningsNumber(),
                    situation.runs() + (int) Math.round(expectedRuns + 5), situation.wickets(),
                    simBallsAfterOver, situation.maxOvers(), situation.target());
            double lowCase = winProbabilityService.computeWinProbability(
                    situation.format(), situation.inningsNumber(),
                    situation.runs() + Math.max(2, (int) Math.round(expectedRuns - 4)),
                    Math.min(10, situation.wickets() + 1),
                    simBallsAfterOver, situation.maxOvers(), situation.target());
            double winProbSwing = round1(Math.abs(highCase - lowCase));

            boolean isFinalOver = overNum == situation.maxOvers();
            double rrrGap = situation.requiredRunRate() != null
                    ? Math.max(0.0, expectedRuns - situation.requiredRunRate())
                    : 0.0;

            String opportunitySide;
            if (isFinalOver && situation.runsRequired() != null && situation.runsRequired() >= 10) {
                opportunitySide = "DECISIVE_CLIMAX";
            } else if (weightedEco >= 9.0 || rrrGap >= 0.5) {
                opportunitySide = "BATTING_OPPORTUNITY";
            } else {
                opportunitySide = "BOWLING_THREAT";
            }

            double impactScore = round1(Math.min(100.0,
                    (winProbSwing * 1.35) + (Math.abs(expectedRuns - 8.5) * 2.5) + (isFinalOver ? 10.0 : 0.0)));

            String rationale = buildOverRationale(
                    overNum, topBowler, topProb, weightedEco, expectedRuns,
                    opportunitySide, situation, bowlersByName.get(topBowler));

            projections.add(new KeyOverProjection(
                    overNum,
                    topBowler,
                    topProb,
                    expectedRuns,
                    expectedWickets,
                    winProbSwing,
                    impactScore,
                    opportunitySide,
                    rationale
            ));
            cumulativeAddedBalls += 6;
        }

        KeyOverProjection keyOver = projections.stream()
                .max(Comparator.comparingDouble(KeyOverProjection::impactScore))
                .orElse(projections.get(0));

        String tacticalSummary = buildMatchTacticalSummary(situation, keyOver, projections);
        return new KeyOverAnalysisResult(keyOver, List.copyOf(projections), tacticalSummary);
    }

    private String buildOverRationale(
            int overNum,
            String topBowler,
            double topProb,
            double weightedEco,
            double expectedRuns,
            String opportunitySide,
            MatchSituation situation,
            BowlerQuotaState bowlerState
    ) {
        String ecoStr = String.format("%.2f", weightedEco);
        String remStr = bowlerState != null ? bowlerState.oversRemaining() + " ov remaining" : "quota estimated";
        if ("DECISIVE_CLIMAX".equals(opportunitySide)) {
            return "Final over (#" + overNum + ") projected to " + topBowler + " (" + topProb
                    + "%, eco " + ecoStr + "). Expect ~" + expectedRuns + " runs with decisive match outcome leverage.";
        }
        if ("BATTING_OPPORTUNITY".equals(opportunitySide)) {
            return topBowler + " is projected for over " + overNum + " (" + topProb + "%, " + remStr
                    + ", eco " + ecoStr + "), offering an expected " + expectedRuns + " runs for the batting side.";
        }
        return topBowler + " is projected for over " + overNum + " (" + topProb + "%, " + remStr
                + ", eco " + ecoStr + "), creating high wicket/containment pressure (~" + expectedRuns + " exp. runs).";
    }

    private String buildMatchTacticalSummary(
            MatchSituation s,
            KeyOverProjection keyOver,
            List<KeyOverProjection> all
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Key over detected: Over ").append(keyOver.overNumber())
                .append(" (projected: ").append(keyOver.projectedBowler())
                .append(" at ").append(keyOver.bowlerProbability()).append("% probability, ")
                .append("expected ").append(keyOver.expectedRuns()).append(" runs, ")
                .append("win-prob swing ").append(keyOver.winProbabilitySwing()).append("%). ");
        sb.append(keyOver.rationale());
        if (s.requiredRunRate() != null) {
            sb.append(" Required run rate is ").append(String.format("%.2f", s.requiredRunRate()))
                    .append(" across ").append(all.size()).append(" analyzed upcoming over(s).");
        }
        return sb.toString();
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public record KeyOverAnalysisResult(
            KeyOverProjection keyOver,
            List<KeyOverProjection> projections,
            String tacticalExplanation
    ) {
    }
}
