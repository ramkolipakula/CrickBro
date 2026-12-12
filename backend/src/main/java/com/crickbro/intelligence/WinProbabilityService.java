package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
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
 * Transparent baseline probability estimator:
 * - T20 / ODI: DLS-resource logistic baseline (uncalibrated until backtested via WinProbabilityEvaluator).
 * - TEST: Dedicated multi-innings lead, remaining wickets/innings, and estimated draw-time heuristic
 *   (distinct from limited-overs formula).
 */
@Component
public class WinProbabilityService {

    public WinProbabilityReport evaluate(MatchSituation situation) {
        return evaluateWithOptionalLead(situation, 0, situation.matchCompleted());
    }

    public WinProbabilityReport evaluateLocalState(MatchState state, MatchSituation situation) {
        if (state == null || state.format() != MatchFormat.TEST) {
            return evaluate(situation);
        }
        int innNum = state.currentInningsNumber();
        int priorLead = 0;
        if (innNum == 2) {
            priorLead = state.innings(1).totalRuns();
        } else if (innNum >= 3) {
            String batTeam = state.currentInnings().battingTeam();
            int batTotal = 0;
            int bowlTotal = 0;
            for (int prev = 1; prev < innNum; prev++) {
                var prevInn = state.innings(prev);
                if (prevInn != null) {
                    if (prevInn.battingTeam().equals(batTeam)) {
                        batTotal += prevInn.totalRuns();
                    } else {
                        bowlTotal += prevInn.totalRuns();
                    }
                }
            }
            priorLead = batTotal - bowlTotal;
        }
        return evaluateWithOptionalLead(situation, priorLead, state.status() == MatchStatus.COMPLETED);
    }

    private WinProbabilityReport evaluateWithOptionalLead(MatchSituation situation, int priorLead, boolean completed) {
        if (situation.format() == MatchFormat.TEST) {
            TestProbabilities tp = computeTestOutcomeProbabilities(
                    situation.inningsNumber(),
                    situation.runs(),
                    situation.wickets(),
                    situation.legalBalls(),
                    situation.target(),
                    priorLead,
                    completed
            );
            double pressureIndex = computePressureIndex(situation, tp.battingWinProb());
            List<WinProbabilityTrendPoint> trend = new ArrayList<>();
            List<TurningPoint> turningPoints = new ArrayList<>();

            List<InningsProgressionPoint> history = situation.progressionHistory();
            if (history != null && !history.isEmpty()) {
                double prevProb = 40.0;
                List<TurningPoint> candidateSwings = new ArrayList<>();
                for (InningsProgressionPoint pt : history) {
                    double p = computeTestOutcomeProbabilities(
                            situation.inningsNumber(),
                            pt.runs(),
                            pt.wickets(),
                            pt.legalBalls(),
                            situation.target(),
                            priorLead,
                            false
                    ).battingWinProb();
                    trend.add(new WinProbabilityTrendPoint(pt.label(), pt.overNumber(), pt.runs(), pt.wickets(), p,
                            computeTestOutcomeProbabilities(
                                    situation.inningsNumber(), pt.runs(), pt.wickets(), pt.legalBalls(),
                                    situation.target(), priorLead, false).bowlingWinProb()));
                    double delta = roundPct(p - prevProb);
                    if (Math.abs(delta) >= 4.0) {
                        String dir = delta > 0 ? "Batting momentum surge" : "Bowling breakthrough / squeeze";
                        candidateSwings.add(new TurningPoint(pt.label(), dir + " (" + pt.runs() + "/" + pt.wickets() + ")", delta));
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
                        tp.battingWinProb(),
                        tp.bowlingWinProb()
                ));
            }

            return new WinProbabilityReport(
                    tp.battingWinProb(),
                    tp.bowlingWinProb(),
                    tp.drawProb(),
                    pressureIndex,
                    List.copyOf(trend),
                    turningPoints,
                    "Heuristic Test multi-innings lead, resource, and draw-horizon estimator (Innings " + situation.inningsNumber() + ", distinct from limited-overs model).",
                    "Test model is heuristic and does not account for pitch deterioration, weather delays, or remaining session overs when absent from feed."
            );
        }

        int resolvedMaxOvers = situation.maxOvers() != null
                ? situation.maxOvers()
                : (situation.format() == MatchFormat.ODI ? 50 : 20);

        double currentBatProb = computeWinProbability(
                situation.format(),
                situation.inningsNumber(),
                situation.runs(),
                situation.wickets(),
                situation.legalBalls(),
                resolvedMaxOvers,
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
                        resolvedMaxOvers,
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

        String note = "Baseline DLS-resource logistic model ("
                + situation.format().name() + ", Innings " + situation.inningsNumber() + ").";
        String limitations = "Baseline heuristic model (not presented as commercially calibrated). Run Backtest Calibration to verify Brier score, log loss, and decile calibration on archived Cricsheet matches.";

        return new WinProbabilityReport(
                currentBatProb,
                currentBowlProb,
                null,
                pressureIndex,
                List.copyOf(trend),
                turningPoints,
                note,
                limitations
        );
    }

    public double computeWinProbability(
            MatchFormat format,
            int inningsNumber,
            int runs,
            int wickets,
            int legalBalls,
            Integer maxOvers,
            Integer target
    ) {
        if (format == MatchFormat.TEST) {
            return computeTestOutcomeProbabilities(inningsNumber, runs, wickets, legalBalls, target, 0, false)
                    .battingWinProb();
        }
        int resolvedMaxOvers = maxOvers != null ? maxOvers : (format == MatchFormat.ODI ? 50 : 20);
        int maxBalls = Math.max(6, resolvedMaxOvers * 6);
        int ballsRemaining = Math.max(0, maxBalls - legalBalls);
        int wicketsRemaining = Math.max(0, 10 - wickets);

        if (inningsNumber == 2 && target != null) {
            int runsRequired = target - runs;
            if (runsRequired <= 0) {
                return 100.0;
            }
            if (ballsRemaining == 0 || wicketsRemaining == 0) {
                return runsRequired == 1 ? 50.0 : 0.0;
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

        double parTotal = format == MatchFormat.ODI ? 275.0 : 168.0;
        if (ballsRemaining == 0 || wicketsRemaining == 0) {
            double diff = runs - parTotal;
            return clampLivePct((1.0 / (1.0 + Math.exp(-diff / 22.0))) * 100.0);
        }

        double resources = resourceFraction(ballsRemaining, wicketsRemaining, maxBalls);
        double crr = legalBalls > 0 ? (runs * 6.0) / legalBalls : (parTotal / resolvedMaxOvers);
        double remainingPar = parTotal * resources;
        double rateFactor = Math.min(1.25, Math.max(0.75, crr / (parTotal / resolvedMaxOvers)));
        double projectedScore = runs + remainingPar * (0.7 + 0.3 * rateFactor);
        double diff = projectedScore - parTotal;
        double scale = format == MatchFormat.ODI ? 34.0 : 22.0;
        double prob = 1.0 / (1.0 + Math.exp(-diff / scale));
        return clampLivePct(prob * 100.0);
    }

    public TestProbabilities computeTestOutcomeProbabilities(
            int inningsNumber,
            int runs,
            int wickets,
            int legalBalls,
            Integer target,
            int priorLeadContext,
            boolean completed
    ) {
        int wicketsRemaining = Math.max(0, 10 - wickets);

        if (inningsNumber == 4 && target != null) {
            int runsRequired = target - runs;
            if (runsRequired <= 0) {
                return new TestProbabilities(100.0, 0.0, 0.0);
            }
            if (wicketsRemaining == 0) {
                if (runsRequired == 1) {
                    return new TestProbabilities(50.0, 50.0, 0.0);
                }
                return new TestProbabilities(0.0, 100.0, 0.0);
            }
            if (completed) {
                return new TestProbabilities(0.0, 0.0, 100.0);
            }

            // Expected remaining 4th innings runs scales nonlinearly with wickets left
            double expectedRemainingRuns = 260.0 * ((1.0 - Math.exp(-0.24 * wicketsRemaining)) / (1.0 - Math.exp(-2.4)));
            // Draw probability in 4th innings rises when chasing team defends >160 runs with >=5 wickets left & late overs
            double oversElapsed = legalBalls / 6.0;
            double drawSignal = Math.max(0.0, (wicketsRemaining / 10.0) * Math.min(1.0, runsRequired / 180.0))
                    * (oversElapsed > 50 ? 0.45 : 0.25);
            double drawProb = Math.min(48.0, Math.max(4.0, roundPct(drawSignal * 100.0)));
            double decisivePool = 100.0 - drawProb;

            double delta = expectedRemainingRuns - runsRequired;
            double winShare = 1.0 / (1.0 + Math.exp(-delta / 55.0));
            double batWin = roundPct(decisivePool * winShare);
            double bowlWin = roundPct(Math.max(0.0, decisivePool - batWin));
            return new TestProbabilities(batWin, bowlWin, drawProb);
        }

        // Innings 1, 2, or 3 in Test match
        double expectedTeamRemaining = 320.0 * ((1.0 - Math.exp(-0.23 * wicketsRemaining)) / (1.0 - Math.exp(-2.3)));
        double projectedInnings = runs + expectedTeamRemaining;

        double advantage;
        if (inningsNumber == 1) {
            advantage = projectedInnings - 340.0;
        } else if (inningsNumber == 2) {
            // priorLeadContext holds innings 1 total
            advantage = projectedInnings - Math.max(200.0, priorLeadContext);
        } else {
            // Innings 3: priorLeadContext holds net (batTeam - bowlTeam) prior innings difference
            advantage = priorLeadContext + projectedInnings - 220.0;
        }

        double oversFactor = Math.min(1.0, (legalBalls / 6.0) / 140.0);
        double drawProb = roundPct(Math.min(42.0, Math.max(16.0, 26.0 + oversFactor * 12.0 - Math.min(12.0, Math.abs(advantage) / 25.0))));
        double decisivePool = 100.0 - drawProb;
        double batShare = 1.0 / (1.0 + Math.exp(-advantage / 110.0));
        double batWin = roundPct(decisivePool * batShare);
        double bowlWin = roundPct(Math.max(0.0, decisivePool - batWin));
        return new TestProbabilities(batWin, bowlWin, drawProb);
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
        double parRate = s.format() == MatchFormat.TEST ? 3.4 : (s.format() == MatchFormat.ODI ? 5.5 : 8.5);
        if (s.requiredRunRate() != null) {
            rrrFactor = Math.min(45.0, Math.max(0.0, (s.requiredRunRate() / parRate) * 28.0));
        } else if (s.currentRunRate() != null) {
            double floor = s.format() == MatchFormat.TEST ? 1.8 : 3.0;
            rrrFactor = Math.min(35.0, Math.max(5.0, (parRate / Math.max(floor, s.currentRunRate())) * 18.0));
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

    public record TestProbabilities(double battingWinProb, double bowlingWinProb, double drawProb) {
    }
}
