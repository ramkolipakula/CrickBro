package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.historical.PlayerMatchupService.CompactMatchupSummary;
import com.crickbro.historical.TacticalConstants;
import org.springframework.data.domain.PageRequest;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.BowlingAllocationOption;
import com.crickbro.intelligence.IntelligenceModels.ConfidenceLevel;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.OverBowlerAssignment;
import com.crickbro.persistence.HistoricalTacticalEventEntity;
import com.crickbro.persistence.HistoricalTacticalEventRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Predicts probabilistic upcoming-over bowling allocations subject to:
 * - Remaining bowler quotas (unlimited in Test/multi-day)
 * - No consecutive overs by the same bowler
 * - Format & match-phase leverage (T20/ODI death vs middle/powerplay; Test attack cycles)
 * - Historical batter-vs-bowler matchups & archived tactical patterns when present
 */
@Component
public class BowlingAllocationPredictor {

    private static final int MAX_PLAN_HORIZON_OVERS = 5;
    private static final int TEST_HORIZON_OVERS = 4;

    private final PlayerMatchupService playerMatchupService;
    private final HistoricalTacticalEventRepository tacticalEventRepository;

    public BowlingAllocationPredictor() {
        this(null, null);
    }

    @Autowired
    public BowlingAllocationPredictor(
            @Autowired(required = false) PlayerMatchupService playerMatchupService,
            @Autowired(required = false) HistoricalTacticalEventRepository tacticalEventRepository
    ) {
        this.playerMatchupService = playerMatchupService;
        this.tacticalEventRepository = tacticalEventRepository;
    }

    public AllocationPredictionResult predict(MatchSituation situation) {
        boolean isTest = situation.format() == MatchFormat.TEST || situation.maxOvers() == null;
        int remainingTeamBalls = isTest
                ? (situation.matchCompleted() ? 0 : TEST_HORIZON_OVERS * 6)
                : Math.max(0, situation.maxOvers() * 6 - situation.legalBalls());

        if (situation.matchCompleted() || remainingTeamBalls == 0 || situation.wickets() >= 10) {
            return new AllocationPredictionResult(
                    List.of(),
                    Map.of(),
                    ConfidenceLevel.HIGH,
                    "Innings/match already completed; no remaining overs to allocate."
            );
        }

        int currentOverDisplay = (situation.legalBalls() / 6) + 1;
        boolean midOver = situation.legalBalls() % 6 != 0;
        int fullOversRemaining = isTest ? TEST_HORIZON_OVERS : (remainingTeamBalls + 5) / 6;
        int horizon = isTest ? TEST_HORIZON_OVERS : Math.min(MAX_PLAN_HORIZON_OVERS, fullOversRemaining);

        List<BowlerQuotaState> activeWithQuota = situation.bowlers().stream()
                .filter(b -> b.maxOversAllowed() == null || b.legalBallsRemaining() > 0)
                .toList();

        List<BowlerQuotaState> provenBowlers = activeWithQuota.stream()
                .filter(b -> b.legalBallsBowled() > 0)
                .toList();

        ConfidenceLevel confidence;
        String confidenceReason;
        if (provenBowlers.size() >= 3) {
            confidence = ConfidenceLevel.HIGH;
            confidenceReason = provenBowlers.size() + " bowlers with observed match figures and remaining availability.";
        } else if (provenBowlers.size() >= 2 || activeWithQuota.size() >= 2) {
            confidence = ConfidenceLevel.MEDIUM;
            confidenceReason = "Limited bowler sample (" + provenBowlers.size()
                    + " bowled so far); remaining slots estimated from available squad/quota.";
        } else {
            confidence = ConfidenceLevel.LOW;
            confidenceReason = "Insufficient bowler quota data (" + activeWithQuota.size()
                    + " identified bowler available); projections carry low confidence.";
        }

        // Precompute real H2H matchup adjustments against crease batters when archive service is wired
        Map<String, BowlerMatchupSignal> matchupSignals = computeMatchupSignals(situation, activeWithQuota);
        PatternContext patternContext = loadHistoricalPatternContext(situation, currentOverDisplay);

        List<BowlerCandidate> pool = new ArrayList<>();
        Map<String, Integer> quotaOvers = new LinkedHashMap<>();
        int totalIdentifiableOvers = 0;

        for (BowlerQuotaState b : activeWithQuota) {
            int oversLeft = b.maxOversAllowed() == null
                    ? horizon
                    : b.legalBallsRemaining() / 6;
            if (b.currentlyMidOver() && (b.maxOversAllowed() == null || b.legalBallsRemaining() > 0)) {
                oversLeft = Math.max(oversLeft, 1);
            }
            if (oversLeft > 0) {
                BowlerMatchupSignal sig = matchupSignals.get(b.name());
                double adjustedQuality = b.bowlingQualityScore() + (sig != null ? sig.scoreDelta() : 0.0);
                pool.add(new BowlerCandidate(
                        b.name(), adjustedQuality, b.economy(), b.wickets(), b.legalBallsBowled(),
                        sig != null ? sig.note() : null));
                quotaOvers.put(b.name(), oversLeft);
                totalIdentifiableOvers += oversLeft;
            }
        }

        if (totalIdentifiableOvers < horizon) {
            int deficit = horizon - totalIdentifiableOvers;
            int perPlaceholder = Math.max(1, (deficit + 1) / 2);
            double fallbackEco = isTest ? 3.8 : (situation.format() == MatchFormat.ODI ? 6.2 : 9.2);
            pool.add(new BowlerCandidate("Unspecified Bowler A (XI)", -1.25, fallbackEco, 0, 0, null));
            quotaOvers.put("Unspecified Bowler A (XI)", perPlaceholder);
            if (deficit > 1) {
                pool.add(new BowlerCandidate("Unspecified Bowler B (XI)", -1.35, fallbackEco + 0.2, 0, 0, null));
                quotaOvers.put("Unspecified Bowler B (XI)", deficit);
            }
            confidence = ConfidenceLevel.LOW;
        }

        double maxQuality = pool.stream().mapToDouble(BowlerCandidate::quality).max().orElse(0.0);

        List<ScoredSequence> sequences = new ArrayList<>();
        String initialForbidden = midOver ? null : situation.lastCompletedOverBowler();
        String forcedFirstBowler = midOver ? findMidOverBowler(activeWithQuota, situation.lastCompletedOverBowler()) : null;

        searchAllocations(
                0,
                horizon,
                currentOverDisplay,
                situation.format(),
                situation.maxOvers(),
                initialForbidden,
                forcedFirstBowler,
                pool,
                quotaOvers,
                maxQuality,
                patternContext,
                new ArrayList<>(),
                0.0,
                sequences
        );

        if (sequences.isEmpty()) {
            return new AllocationPredictionResult(
                    List.of(), Map.of(), ConfidenceLevel.LOW,
                    "No feasible bowling allocation satisfied consecutive-over and quota constraints.");
        }

        sequences.sort(Comparator.comparingDouble(ScoredSequence::score).reversed());
        List<ScoredSequence> top = sequences.stream().limit(6).toList();

        double maxScore = top.get(0).score();
        double sumExp = 0.0;
        double[] weights = new double[top.size()];
        for (int i = 0; i < top.size(); i++) {
            weights[i] = Math.exp((top.get(i).score() - maxScore) / 1.4);
            sumExp += weights[i];
        }

        Map<Integer, Map<String, Double>> overBowlerDist = new LinkedHashMap<>();
        List<BowlingAllocationOption> options = new ArrayList<>();

        for (int i = 0; i < top.size(); i++) {
            double prob = Math.round((weights[i] / sumExp) * 1000.0) / 10.0;
            ScoredSequence seq = top.get(i);
            List<OverBowlerAssignment> assignments = new ArrayList<>();
            for (int step = 0; step < seq.bowlers().size(); step++) {
                int overNum = currentOverDisplay + step;
                String bw = seq.bowlers().get(step);
                assignments.add(new OverBowlerAssignment(overNum, bw, prob));
                overBowlerDist
                        .computeIfAbsent(overNum, k -> new LinkedHashMap<>())
                        .merge(bw, weights[i] / sumExp, Double::sum);
            }
            if (i < 4) {
                options.add(new BowlingAllocationOption(
                        i + 1,
                        prob,
                        assignments,
                        buildAllocationRationale(assignments, pool, patternContext, situation.format())
                ));
            }
        }

        Map<Integer, Map<String, Double>> normalizedPerOver = new LinkedHashMap<>();
        overBowlerDist.forEach((over, map) -> {
            Map<String, Double> pctMap = new LinkedHashMap<>();
            map.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(e -> pctMap.put(e.getKey(), Math.round(e.getValue() * 1000.0) / 10.0));
            normalizedPerOver.put(over, pctMap);
        });

        return new AllocationPredictionResult(options, normalizedPerOver, confidence, confidenceReason);
    }

    private void searchAllocations(
            int step,
            int horizon,
            int startOverNumber,
            MatchFormat format,
            Integer maxOvers,
            String prevBowler,
            String forcedFirstBowler,
            List<BowlerCandidate> pool,
            Map<String, Integer> remainingQuota,
            double maxQuality,
            PatternContext patternContext,
            List<String> path,
            double runningScore,
            List<ScoredSequence> out
    ) {
        if (step == horizon) {
            out.add(new ScoredSequence(List.copyOf(path), runningScore));
            return;
        }
        if (out.size() > 500) {
            return;
        }

        int overNum = startOverNumber + step;
        boolean isTest = format == MatchFormat.TEST || maxOvers == null;
        boolean isFinalOver = !isTest && overNum == maxOvers;
        boolean isDeathPhase = !isTest && isHighLeveragePhase(format, overNum, maxOvers);

        List<BowlerCandidate> ordered = new ArrayList<>(pool);
        ordered.sort(Comparator.comparingDouble(BowlerCandidate::quality).reversed());

        for (BowlerCandidate c : ordered) {
            int rem = remainingQuota.getOrDefault(c.name(), 0);
            if (rem <= 0) continue;
            if (step == 0 && forcedFirstBowler != null && !c.name().equals(forcedFirstBowler)) continue;
            if (c.name().equals(prevBowler)) continue;

            double provenBonus = c.legalBalls() > 0 ? 0.35 : -0.35;
            double deathBias = isDeathPhase ? (1.35 + patternContext.strikeBowlerDeathShare() * 0.4) : 0.9;
            double stepScore = isDeathPhase
                    ? (c.quality() * (isFinalOver ? 1.75 : deathBias) + provenBonus)
                    : (c.quality() * 0.95 + provenBonus * 0.5);

            if (isFinalOver && c.quality() >= maxQuality - 0.15 && c.legalBalls() > 0) {
                stepScore += 1.4;
            }
            if (isTest && c.wickets() > 0) {
                stepScore += Math.min(0.8, c.wickets() * 0.25);
            }

            remainingQuota.put(c.name(), rem - 1);
            path.add(c.name());
            searchAllocations(
                    step + 1, horizon, startOverNumber, format, maxOvers,
                    c.name(), null, pool, remainingQuota, maxQuality, patternContext,
                    path, runningScore + stepScore, out
            );
            path.remove(path.size() - 1);
            remainingQuota.put(c.name(), rem);
        }
    }

    private boolean isHighLeveragePhase(MatchFormat format, int overNum, Integer maxOvers) {
        if (maxOvers == null || maxOvers < 10) {
            return maxOvers != null && overNum >= maxOvers;
        }
        if (format == MatchFormat.ODI) {
            return overNum >= Math.max(1, maxOvers - Math.max(4, maxOvers / 5));
        }
        return overNum >= Math.max(1, maxOvers - 4);
    }

    private Map<String, BowlerMatchupSignal> computeMatchupSignals(
            MatchSituation situation,
            List<BowlerQuotaState> activeWithQuota
    ) {
        Map<String, BowlerMatchupSignal> map = new LinkedHashMap<>();
        if (playerMatchupService == null || situation.currentBatters() == null || situation.currentBatters().isEmpty()) {
            return map;
        }
        double parSr = situation.format() == MatchFormat.TEST ? 55.0 : (situation.format() == MatchFormat.ODI ? 88.0 : 132.0);
        List<String> batterNames = situation.currentBatters().stream().map(BatterContext::name).toList();
        List<String> bowlerNames = activeWithQuota.stream().map(BowlerQuotaState::name).toList();
        Map<String, CompactMatchupSummary> batchedMatchups = playerMatchupService.summarizeActivePairs(
                batterNames, bowlerNames, situation.format()
        );
        for (BowlerQuotaState b : activeWithQuota) {
            double totalDelta = 0.0;
            String bestNote = null;
            for (BatterContext bat : situation.currentBatters()) {
                CompactMatchupSummary s = batchedMatchups.get(PlayerMatchupService.pairKey(bat.name(), b.name()));
                if (s != null) {
                    if (s.hasHistoricalData() && s.ballsFaced() >= 6) {
                        double srDiff = (parSr - s.strikeRate()) / 80.0;
                        double wktBonus = Math.min(0.6, s.dismissals() * 0.25);
                        totalDelta += Math.max(-0.55, Math.min(0.75, srDiff + wktBonus));
                        if (bestNote == null) {
                            bestNote = "H2H vs " + bat.name() + ": " + s.runs() + " off " + s.ballsFaced() + "b (" + s.dismissals() + " wkt)";
                        }
                    }
                }
            }
            if (totalDelta != 0.0 || bestNote != null) {
                map.put(b.name(), new BowlerMatchupSignal(totalDelta, bestNote));
            }
        }
        return map;
    }

    public PatternContext loadHistoricalPatternContext(MatchSituation s, int currentOverDisplay) {
        if (tacticalEventRepository == null) {
            return new PatternContext(0.0, 0);
        }
        try {
            String phase = classifyPhaseLabel(s.format(), currentOverDisplay, s.maxOvers());
            List<HistoricalTacticalEventEntity> samePhase = tacticalEventRepository
                    .findByFormatAndMatchPhaseOrderByMatchDateDesc(s.format().name(), phase, PageRequest.of(0, 200));
            if (samePhase.isEmpty()) {
                return new PatternContext(0.0, 0);
            }
            String deathDeployed = TacticalConstants.DecisionCategory.DEATH_BOWLER_DEPLOYED.name();
            long strikeUsed = samePhase.stream()
                    .filter(e -> deathDeployed.equals(e.getDecisionCategory()))
                    .count();
            return new PatternContext((double) strikeUsed / samePhase.size(), samePhase.size());
        } catch (RuntimeException ex) {
            return new PatternContext(0.0, 0);
        }
    }

    private String classifyPhaseLabel(MatchFormat format, int overNum, Integer maxOvers) {
        if (format == MatchFormat.TEST || maxOvers == null) {
            if (overNum <= 25) return TacticalConstants.MatchPhase.NEW_BALL.name();
            if (overNum >= 80) return TacticalConstants.MatchPhase.SECOND_NEW_BALL.name();
            return TacticalConstants.MatchPhase.MIDDLE_OVERS.name();
        }
        double pct = overNum / (double) Math.max(1, maxOvers);
        if (pct <= 0.30) return TacticalConstants.MatchPhase.POWERPLAY.name();
        if (pct <= 0.75) return TacticalConstants.MatchPhase.MIDDLE.name();
        return TacticalConstants.MatchPhase.DEATH.name();
    }

    private String findMidOverBowler(List<BowlerQuotaState> active, String fallback) {
        return active.stream()
                .filter(BowlerQuotaState::currentlyMidOver)
                .map(BowlerQuotaState::name)
                .findFirst()
                .orElse(fallback);
    }

    private String buildAllocationRationale(
            List<OverBowlerAssignment> assignments,
            List<BowlerCandidate> pool,
            PatternContext patternContext,
            MatchFormat format
    ) {
        if (assignments.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < assignments.size(); i++) {
            OverBowlerAssignment a = assignments.get(i);
            if (i > 0) sb.append(" -> ");
            sb.append("Over ").append(a.overNumber()).append(": ").append(a.bowler());
        }
        pool.stream()
                .filter(c -> c.legalBalls() > 0)
                .max(Comparator.comparingDouble(BowlerCandidate::quality))
                .ifPresent(ace -> {
                    sb.append(" (prioritizes ").append(ace.name())
                            .append(" eco ").append(String.format("%.2f", ace.economy()));
                    if (ace.matchupNote() != null) {
                        sb.append("; ").append(ace.matchupNote());
                    }
                    sb.append(")");
                });
        if (patternContext.phaseSampleSize() > 0) {
            sb.append(" [Informed by ").append(patternContext.phaseSampleSize())
                    .append(" archived ").append(format.name()).append(" phase overs]");
        }
        return sb.toString();
    }

    private record BowlerMatchupSignal(double scoreDelta, String note) {
    }

    public record PatternContext(double strikeBowlerDeathShare, int phaseSampleSize) {
    }

    private record BowlerCandidate(
            String name,
            double quality,
            double economy,
            int wickets,
            int legalBalls,
            String matchupNote
    ) {
    }

    private record ScoredSequence(List<String> bowlers, double score) {
    }

    public record AllocationPredictionResult(
            List<BowlingAllocationOption> allocations,
            Map<Integer, Map<String, Double>> perOverBowlerProbabilities,
            ConfidenceLevel confidence,
            String confidenceReason
    ) {
    }
}
