package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.historical.PlayerMatchupService.CompactMatchupSummary;
import com.crickbro.intelligence.BowlingAllocationPredictor.AllocationPredictionResult;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.KeyOverProjection;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.persistence.HistoricalTacticalEventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Estimates expected runs, wickets, win-probability swing, and tactical impact
 * for every remaining over using format-aware scoring baselines, batter-vs-bowler H2H history,
 * and dynamic win-probability simulation (never hardcoding a fixed over number).
 */
@Component
public class KeyOverAnalyzer {

    private final WinProbabilityService winProbabilityService;
    private final PlayerMatchupService playerMatchupService;
    private final HistoricalTacticalEventRepository tacticalEventRepository;

    public KeyOverAnalyzer(WinProbabilityService winProbabilityService) {
        this(winProbabilityService, null, null);
    }

    @Autowired
    public KeyOverAnalyzer(
            WinProbabilityService winProbabilityService,
            @Autowired(required = false) PlayerMatchupService playerMatchupService,
            @Autowired(required = false) HistoricalTacticalEventRepository tacticalEventRepository
    ) {
        this.winProbabilityService = winProbabilityService;
        this.playerMatchupService = playerMatchupService;
        this.tacticalEventRepository = tacticalEventRepository;
    }

    public KeyOverAnalysisResult analyze(MatchSituation situation, AllocationPredictionResult allocation) {
        Map<Integer, Map<String, Double>> perOver = allocation.perOverBowlerProbabilities();
        if (perOver.isEmpty() || situation.matchCompleted()) {
            return new KeyOverAnalysisResult(null, List.of(), "No remaining overs to analyze.");
        }

        MatchFormat format = situation.format();
        boolean isTest = format == MatchFormat.TEST || situation.maxOvers() == null;
        double parOverRuns = format == MatchFormat.TEST ? 3.3 : (format == MatchFormat.ODI ? 5.4 : 8.2);
        double parBatterSr = format == MatchFormat.TEST ? 55.0 : (format == MatchFormat.ODI ? 88.0 : 135.0);
        double parWktPerOver = format == MatchFormat.TEST ? 0.16 : (format == MatchFormat.ODI ? 0.17 : 0.22);

        Map<String, BowlerQuotaState> bowlersByName = situation.bowlers().stream()
                .collect(Collectors.toMap(BowlerQuotaState::name, b -> b, (a, b) -> a));

        double avgBatterSr = situation.currentBatters().isEmpty()
                ? parBatterSr
                : situation.currentBatters().stream()
                .mapToDouble(BatterContext::strikeRate)
                .average()
                .orElse(parBatterSr);
        double battingAggressionFactor = Math.min(1.25, Math.max(0.80, avgBatterSr / parBatterSr));

        List<KeyOverProjection> projections = new ArrayList<>();
        int cumulativeAddedBalls = 0;

        Map<String, CompactMatchupSummary> batchedMatchups = (playerMatchupService != null && !situation.currentBatters().isEmpty())
                ? playerMatchupService.summarizeActivePairs(
                        situation.currentBatters().stream().map(BatterContext::name).toList(),
                        perOver.values().stream().map(d -> d.entrySet().iterator().next().getKey()).distinct().toList(),
                        format
                )
                : Map.of();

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
                double eco = (bw != null && bw.legalBallsBowled() > 0 && bw.economy() > 0) ? bw.economy() : parOverRuns;
                double wktPerOver = (bw != null && bw.legalBallsBowled() > 0)
                        ? Math.min(0.65, (bw.wickets() * 6.0) / bw.legalBallsBowled())
                        : parWktPerOver;
                weightedEco += w * eco;
                weightedWicketProb += w * wktPerOver;
                totalWeight += w;
            }
            if (totalWeight > 0) {
                weightedEco /= totalWeight;
                weightedWicketProb /= totalWeight;
            }

            // Integrate historical batter-vs-bowler matchup when >= 6 deliveries observed
            String matchupNote = null;
            if (!batchedMatchups.isEmpty() && !situation.currentBatters().isEmpty()) {
                double matchupSrAdj = 1.0;
                double matchupWktAdj = 0.0;
                int hits = 0;
                for (BatterContext bat : situation.currentBatters()) {
                    CompactMatchupSummary m = batchedMatchups.get(PlayerMatchupService.pairKey(bat.name(), topBowler));
                    if (m != null) {
                        if (m.hasHistoricalData() && m.ballsFaced() >= 6) {
                            double ratio = Math.min(1.30, Math.max(0.72, m.strikeRate() / parBatterSr));
                            matchupSrAdj += (ratio - 1.0) * 0.45;
                            if (m.legalBalls() > 0) {
                                matchupWktAdj += Math.min(0.25, (m.dismissals() * 6.0) / m.legalBalls()) * 0.4;
                            }
                            hits++;
                            if (matchupNote == null) {
                                matchupNote = "H2H " + bat.name() + " vs " + topBowler + ": " + m.runs() + "/"
                                        + m.dismissals() + " (" + m.ballsFaced() + "b, SR " + m.strikeRate() + ")";
                            }
                        }
                    }
                }
                if (hits > 0) {
                    weightedEco = weightedEco * Math.max(0.75, Math.min(1.25, matchupSrAdj));
                    weightedWicketProb = Math.min(0.85, weightedWicketProb + (matchupWktAdj / hits));
                }
            }

            boolean isDeathPhase = !isTest && isDeathPhase(format, overNum, situation.maxOvers());
            boolean isNewBallWindow = isTest && ((overNum <= 10) || (overNum >= 80 && overNum <= 86));
            double phaseMultiplier = isDeathPhase ? (format == MatchFormat.ODI ? 1.15 : 1.12) : 1.0;
            double maxFloor = isTest ? 1.8 : 4.0;
            double maxCeil = isTest ? 7.5 : (format == MatchFormat.ODI ? 13.5 : 18.0);

            double expectedRuns = round1(Math.max(maxFloor, Math.min(maxCeil, weightedEco * phaseMultiplier * battingAggressionFactor)));
            double expectedWickets = round2(Math.min(0.85, weightedWicketProb * (isDeathPhase || isNewBallWindow ? 1.15 : 1.0)));

            int simBallsAfterOver = isTest
                    ? situation.legalBalls() + cumulativeAddedBalls + 6
                    : Math.min(situation.maxOvers() * 6, situation.legalBalls() + cumulativeAddedBalls + 6);
            int swingHighRuns = isTest ? Math.max(2, (int) Math.round(expectedRuns + 3)) : (int) Math.round(expectedRuns + 5);
            int swingLowRuns = isTest ? 1 : Math.max(2, (int) Math.round(expectedRuns - 4));

            double highCase = winProbabilityService.computeWinProbability(
                    format, situation.inningsNumber(),
                    situation.runs() + swingHighRuns, situation.wickets(),
                    simBallsAfterOver, situation.maxOvers(), situation.target());
            double lowCase = winProbabilityService.computeWinProbability(
                    format, situation.inningsNumber(),
                    situation.runs() + swingLowRuns,
                    Math.min(10, situation.wickets() + 1),
                    simBallsAfterOver, situation.maxOvers(), situation.target());
            double winProbSwing = round1(Math.abs(highCase - lowCase));

            boolean isFinalOver = !isTest && overNum == situation.maxOvers();
            double rrrGap = situation.requiredRunRate() != null
                    ? Math.max(0.0, expectedRuns - situation.requiredRunRate())
                    : 0.0;

            String opportunitySide;
            if (isFinalOver && situation.runsRequired() != null && situation.runsRequired() >= 10) {
                opportunitySide = "DECISIVE_CLIMAX";
            } else if (weightedEco >= parOverRuns + 0.6 || rrrGap >= 0.5) {
                opportunitySide = "BATTING_OPPORTUNITY";
            } else {
                opportunitySide = "BOWLING_THREAT";
            }

            double impactScore = round1(Math.min(100.0,
                    (winProbSwing * 1.35) + (Math.abs(expectedRuns - parOverRuns) * 2.5) + (isFinalOver ? 10.0 : 0.0)));

            String rationale = buildOverRationale(
                    overNum, topBowler, topProb, weightedEco, expectedRuns,
                    opportunitySide, situation, bowlersByName.get(topBowler), matchupNote);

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

    private boolean isDeathPhase(MatchFormat format, int overNum, Integer maxOvers) {
        if (maxOvers == null || maxOvers < 10) {
            return false;
        }
        if (format == MatchFormat.ODI) {
            return overNum >= Math.max(1, maxOvers - Math.max(4, maxOvers / 5));
        }
        return overNum >= Math.max(1, maxOvers - 4);
    }

    private String buildOverRationale(
            int overNum,
            String topBowler,
            double topProb,
            double weightedEco,
            double expectedRuns,
            String opportunitySide,
            MatchSituation situation,
            BowlerQuotaState bowlerState,
            String matchupNote
    ) {
        String ecoStr = String.format(Locale.US, "%.2f", weightedEco);
        String remStr = bowlerState != null
                ? (bowlerState.maxOversAllowed() == null ? "unlimited overs" : bowlerState.oversRemaining() + " ov remaining")
                : "availability estimated";
        String base;
        if ("DECISIVE_CLIMAX".equals(opportunitySide)) {
            base = "Final over (#" + overNum + ") projected to " + topBowler + " (" + topProb
                    + "%, eco " + ecoStr + "). Expect ~" + expectedRuns + " runs with decisive match outcome leverage.";
        } else if ("BATTING_OPPORTUNITY".equals(opportunitySide)) {
            base = topBowler + " is projected for over " + overNum + " (" + topProb + "%, " + remStr
                    + ", eco " + ecoStr + "), offering an expected " + expectedRuns + " runs for the batting side.";
        } else {
            base = topBowler + " is projected for over " + overNum + " (" + topProb + "%, " + remStr
                    + ", eco " + ecoStr + "), creating high wicket/containment pressure (~" + expectedRuns + " exp. runs).";
        }
        if (matchupNote != null) {
            return base + " Historical evidence: " + matchupNote + ".";
        }
        return base;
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
            sb.append(" Required run rate is ").append(String.format(Locale.US, "%.2f", s.requiredRunRate()))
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
