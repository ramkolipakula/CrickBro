package com.crickbro.intelligence;

import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.BowlingAllocationOption;
import com.crickbro.intelligence.IntelligenceModels.ConfidenceLevel;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.OverBowlerAssignment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Predicts probabilistic remaining-over bowling allocations subject to:
 * - Remaining bowler quotas
 * - No consecutive overs by the same bowler
 * - Death-over reservation & bowler quality
 */
@Component
public class BowlingAllocationPredictor {

    private static final int MAX_PLAN_HORIZON_OVERS = 5;

    public AllocationPredictionResult predict(MatchSituation situation) {
        int remainingTeamBalls = Math.max(0, situation.maxOvers() * 6 - situation.legalBalls());
        if (situation.matchCompleted() || remainingTeamBalls == 0 || situation.wickets() >= 10) {
            return new AllocationPredictionResult(
                    List.of(),
                    Map.of(),
                    ConfidenceLevel.HIGH,
                    "Innings/match already completed; no remaining overs to allocate."
            );
        }

        int currentOverDisplay = (situation.legalBalls() / 6) + 1; // 1-indexed upcoming/current over
        boolean midOver = situation.legalBalls() % 6 != 0;
        int fullOversRemaining = (remainingTeamBalls + 5) / 6;
        int horizon = Math.min(MAX_PLAN_HORIZON_OVERS, fullOversRemaining);

        List<BowlerQuotaState> activeWithQuota = situation.bowlers().stream()
                .filter(b -> b.legalBallsRemaining() > 0)
                .toList();

        List<BowlerQuotaState> provenBowlers = activeWithQuota.stream()
                .filter(b -> b.legalBallsBowled() > 0)
                .toList();

        ConfidenceLevel confidence;
        String confidenceReason;
        if (provenBowlers.size() >= 3) {
            confidence = ConfidenceLevel.HIGH;
            confidenceReason = provenBowlers.size() + " bowlers with observed match figures and remaining quota.";
        } else if (provenBowlers.size() >= 2 || activeWithQuota.size() >= 2) {
            confidence = ConfidenceLevel.MEDIUM;
            confidenceReason = "Limited bowler sample (" + provenBowlers.size()
                    + " bowled so far); remaining slots estimated from available quota.";
        } else {
            confidence = ConfidenceLevel.LOW;
            confidenceReason = "Insufficient bowler quota data (" + activeWithQuota.size()
                    + " identified bowler with remaining quota); projections carry low confidence.";
        }

        // Build candidate pool, adding placeholder slot only if identified quotas cannot cover horizon
        List<BowlerCandidate> pool = new ArrayList<>();
        Map<String, Integer> quotaOvers = new LinkedHashMap<>();
        int totalIdentifiableOvers = 0;
        for (BowlerQuotaState b : activeWithQuota) {
            int oversLeft = b.legalBallsRemaining() / 6;
            if (b.currentlyMidOver() && b.legalBallsRemaining() > 0) {
                oversLeft = Math.max(oversLeft, 1);
            }
            if (oversLeft > 0) {
                pool.add(new BowlerCandidate(b.name(), b.bowlingQualityScore(), b.economy(), b.wickets(), b.legalBallsBowled()));
                quotaOvers.put(b.name(), oversLeft);
                totalIdentifiableOvers += oversLeft;
            }
        }
        if (totalIdentifiableOvers < horizon) {
            int deficit = horizon - totalIdentifiableOvers;
            int perPlaceholder = Math.max(1, (deficit + 1) / 2);
            pool.add(new BowlerCandidate("Unspecified Bowler A (XI)", -0.5, 9.0, 0, 0));
            quotaOvers.put("Unspecified Bowler A (XI)", perPlaceholder);
            if (deficit > 1) {
                pool.add(new BowlerCandidate("Unspecified Bowler B (XI)", -0.6, 9.1, 0, 0));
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
                situation.maxOvers(),
                initialForbidden,
                forcedFirstBowler,
                pool,
                quotaOvers,
                maxQuality,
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
                        buildAllocationRationale(assignments, pool)
                ));
            }
        }

        // Normalize per-over distribution to percentages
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
            int maxOvers,
            String prevBowler,
            String forcedFirstBowler,
            List<BowlerCandidate> pool,
            Map<String, Integer> remainingQuota,
            double maxQuality,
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
        boolean isFinalOver = overNum == maxOvers;
        boolean isDeathPhase = maxOvers >= 10 && overNum >= Math.max(1, maxOvers - 4);

        List<BowlerCandidate> ordered = new ArrayList<>(pool);
        ordered.sort(Comparator.comparingDouble(BowlerCandidate::quality).reversed());

        for (BowlerCandidate c : ordered) {
            int rem = remainingQuota.getOrDefault(c.name(), 0);
            if (rem <= 0) continue;
            if (step == 0 && forcedFirstBowler != null && !c.name().equals(forcedFirstBowler)) continue;
            if (c.name().equals(prevBowler)) continue;

            double stepScore = 0.0;
            if (isDeathPhase) {
                stepScore += c.quality() * (isFinalOver ? 1.75 : 1.35);
            } else {
                stepScore += c.quality() * 0.9;
            }
            // Slight bonus for reserving highest-quality bowler for final over when eligible
            if (isFinalOver && c.quality() >= maxQuality - 0.15) {
                stepScore += 1.4;
            }

            remainingQuota.put(c.name(), rem - 1);
            path.add(c.name());
            searchAllocations(
                    step + 1, horizon, startOverNumber, maxOvers,
                    c.name(), null, pool, remainingQuota, maxQuality,
                    path, runningScore + stepScore, out
            );
            path.remove(path.size() - 1);
            remainingQuota.put(c.name(), rem);
        }
    }

    private String findMidOverBowler(List<BowlerQuotaState> active, String fallback) {
        return active.stream()
                .filter(BowlerQuotaState::currentlyMidOver)
                .map(BowlerQuotaState::name)
                .findFirst()
                .orElse(fallback);
    }

    private String buildAllocationRationale(List<OverBowlerAssignment> assignments, List<BowlerCandidate> pool) {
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
                .ifPresent(ace -> sb.append(" (prioritizes ").append(ace.name())
                        .append(" eco ").append(String.format("%.2f", ace.economy())).append(" in high-leverage overs)"));
        return sb.toString();
    }

    private record BowlerCandidate(String name, double quality, double economy, int wickets, int legalBalls) {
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
