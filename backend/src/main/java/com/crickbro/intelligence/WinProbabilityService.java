package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.IntelligenceModels.InningsProgressionPoint;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.TurningPoint;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityTrendPoint;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Transparent baseline DLS-resource logistic win probability model.
 * No LLM or hardcoded outcome guesses; calibrated around balls/wickets resource decay.
 */
@Component
public class WinProbabilityService {

    public WinProbabilityReport evaluate(MatchSituation situation) {
        double currentBatProb = computeWinProbability(
                situation.format(),
                situation.inningsNumber(),
                situation.runs(),
                situation.wickets(),
                situation.legalBalls(),
                situation.maxOvers(),
                situation.target()
        );
        double currentBowlProb = roundPct(100.0 - currentBatProb);
        double pressureIndex = computePressureIndex(situation, currentBatProb);

        List<WinProbabilityTrendPoint> trend = new ArrayList<>();
        List<TurningPoint> turningPoints = new ArrayList<>();

        List<InningsProgressionPoint> history = situation.progressionHistory();
        if (history != null && !history.isEmpty()) {
            double prevProb = 50.0;
            List<TurningPoint> candidateSwings = new ArrayList<>();

            for (InningsProgressionPoint pt : history) {
                double p = computeWinProbability(
                        situation.format(),
                        situation.inningsNumber(),
                        pt.runs(),
                        pt.wickets(),
                        pt.legalBalls(),
                        situation.maxOvers(),
                        situation.target()
                );
                trend.add(new WinProbabilityTrendPoint(
                        pt.label(),
                        pt.overNumber(),
                        pt.runs(),
                        pt.wickets(),
                        p,
                        roundPct(100.0 - p)
                ));
                double delta = roundPct(p - prevProb);
                if (Math.abs(delta) >= 4.0) {
                    String dir = delta > 0 ? "Batting momentum surge" : "Bowling breakthrough / squeeze";
                    candidateSwings.add(new TurningPoint(
                            pt.label(),
                            dir + " (" + pt.runs() + "/" + pt.wickets() + ")",
                            delta
                    ));
                }
                prevProb = p;
            }
            turningPoints = candidateSwings.stream()
                    .sorted(Comparator.comparingDouble((TurningPoint t) -> Math.abs(t.battingWinProbDelta())).reversed())
                    .limit(3)
                    .toList();
        } else {
            trend.add(new WinProbabilityTrendPoint(
                    MatchFormat.formatLegalBallsAsOvers(situation.legalBalls()) + " ov",
                    situation.legalBalls() / 6,
                    situation.runs(),
                    situation.wickets(),
                    currentBatProb,
                    currentBowlProb
            ));
        }

        String note = "Transparent baseline DLS-resource logistic model ("
                + situation.format().name() + ", Innings " + situation.inningsNumber() + ").";

        return new WinProbabilityReport(
                currentBatProb,
                currentBowlProb,
                pressureIndex,
                List.copyOf(trend),
                turningPoints,
                note
        );
    }

    public double computeWinProbability(
            MatchFormat format,
            int inningsNumber,
            int runs,
            int wickets,
            int legalBalls,
            int maxOvers,
            Integer target
    ) {
        int maxBalls = Math.max(6, maxOvers * 6);
        int ballsRemaining = Math.max(0, maxBalls - legalBalls);
        int wicketsRemaining = Math.max(0, 10 - wickets);

        if (inningsNumber == 2 && target != null) {
            int runsRequired = target - runs;
            if (runsRequired <= 0) {
                return 100.0;
            }
            if (ballsRemaining == 0 || wicketsRemaining == 0) {
                return runsRequired == 1 ? 50.0 : 0.0; // scores level = tie
            }

            double resources = resourceFraction(ballsRemaining, wicketsRemaining, maxBalls);
            double parTotal = format == MatchFormat.ODI ? 275.0 : 170.0;
            double effectiveParBase = Math.max(parTotal, target * 0.90);
            double expectedRemainingRuns = effectiveParBase * resources;

            double delta = expectedRemainingRuns - runsRequired;
            double scale = Math.max(6.0, Math.sqrt(ballsRemaining) * 3.0);
            double prob = 1.0 / (1.0 + Math.exp(-delta / scale));
            return clampLivePct(prob * 100.0);
        }

        // First innings or missing target: compare projected final score vs format par
        double parTotal = format == MatchFormat.ODI ? 275.0 : (format == MatchFormat.TEST ? 350.0 : 168.0);
        if (ballsRemaining == 0 || wicketsRemaining == 0) {
            double diff = runs - parTotal;
            return clampLivePct((1.0 / (1.0 + Math.exp(-diff / 22.0))) * 100.0);
        }

        double resources = resourceFraction(ballsRemaining, wicketsRemaining, maxBalls);
        double crr = legalBalls > 0 ? (runs * 6.0) / legalBalls : (parTotal / maxOvers);
        double remainingPar = parTotal * resources;
        double rateFactor = Math.min(1.25, Math.max(0.75, crr / (parTotal / maxOvers)));
        double projectedScore = runs + remainingPar * (0.7 + 0.3 * rateFactor);
        double diff = projectedScore - parTotal;
        double scale = format == MatchFormat.ODI ? 34.0 : 22.0;
        double prob = 1.0 / (1.0 + Math.exp(-diff / scale));
        return clampLivePct(prob * 100.0);
    }

    public double resourceFraction(int ballsRemaining, int wicketsRemaining, int maxBalls) {
        if (ballsRemaining <= 0 || wicketsRemaining <= 0) {
            return 0.0;
        }
        double bFrac = Math.min(1.0, Math.max(0.0, ballsRemaining / (double) maxBalls));
        double wFactor = (1.0 - Math.exp(-0.26 * wicketsRemaining)) / (1.0 - Math.exp(-0.26 * 10.0));
        return Math.pow(bFrac, 0.85) * wFactor;
    }

    private double computePressureIndex(MatchSituation s, double battingWinProb) {
        if (s.matchCompleted()) {
            return 0.0;
        }
        double rrrFactor = 0.0;
        if (s.requiredRunRate() != null) {
            double parRate = s.format() == MatchFormat.ODI ? 5.5 : 8.5;
            rrrFactor = Math.min(45.0, Math.max(0.0, (s.requiredRunRate() / parRate) * 28.0));
        } else if (s.currentRunRate() != null) {
            double parRate = s.format() == MatchFormat.ODI ? 5.5 : 8.5;
            rrrFactor = Math.min(35.0, Math.max(5.0, (parRate / Math.max(3.0, s.currentRunRate())) * 18.0));
        }
        double wicketPressure = Math.min(35.0, s.wickets() * 3.5);
        double closeness = 20.0 * (1.0 - Math.abs(battingWinProb - 50.0) / 50.0);
        return roundPct(Math.min(100.0, Math.max(0.0, rrrFactor + wicketPressure + closeness)));
    }

    private static double clampLivePct(double pct) {
        return roundPct(Math.min(99.0, Math.max(1.0, pct)));
    }

    private static double roundPct(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
