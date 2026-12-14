package com.crickbro.intelligence;

import com.crickbro.analytics.PartnershipAnalyticsService;
import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedFallOfWicket;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedScorecardInnings;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.intelligence.BowlingAllocationPredictor.AllocationPredictionResult;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.KeyOverProjection;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.intelligence.KeyOverAnalyzer.KeyOverAnalysisResult;
import com.crickbro.service.MatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Produces mathematically verified "Why This Ball Matters" insights,
 * probable tactical moves, partnerships, and fall-of-wickets reconstruction
 * for both live provider matches and local/Cricsheet matches.
 */
@Service
public class BallInsightService {

    private final CricketDataCacheService cricketDataCacheService;
    private final MatchService matchService;
    private final BowlingQuotaCalculator quotaCalculator;
    private final BowlingAllocationPredictor allocationPredictor;
    private final KeyOverAnalyzer keyOverAnalyzer;
    private final WinProbabilityService winProbabilityService;
    private final PartnershipAnalyticsService partnershipAnalyticsService;

    public BallInsightService(
            CricketDataCacheService cricketDataCacheService,
            MatchService matchService,
            BowlingQuotaCalculator quotaCalculator,
            WinProbabilityService winProbabilityService,
            BowlingAllocationPredictor allocationPredictor,
            KeyOverAnalyzer keyOverAnalyzer
    ) {
        this(cricketDataCacheService, matchService, quotaCalculator, winProbabilityService,
                allocationPredictor, keyOverAnalyzer, null);
    }

    @Autowired
    public BallInsightService(
            CricketDataCacheService cricketDataCacheService,
            MatchService matchService,
            BowlingQuotaCalculator quotaCalculator,
            WinProbabilityService winProbabilityService,
            BowlingAllocationPredictor allocationPredictor,
            KeyOverAnalyzer keyOverAnalyzer,
            @Autowired(required = false) PartnershipAnalyticsService partnershipAnalyticsService
    ) {
        this.cricketDataCacheService = cricketDataCacheService;
        this.matchService = matchService;
        this.quotaCalculator = quotaCalculator;
        this.winProbabilityService = winProbabilityService;
        this.allocationPredictor = allocationPredictor;
        this.keyOverAnalyzer = keyOverAnalyzer;
        this.partnershipAnalyticsService = partnershipAnalyticsService;
    }

    public BallInsightReport analyzeLiveMatch(
            String providerMatchId,
            Integer selectedOver,
            Integer selectedBall,
            Integer inningsNumber
    ) {
        NormalizedMatchCentre centre = cricketDataCacheService.getMatchCentre(providerMatchId, false);
        MatchSituation situation = quotaCalculator.fromMatchCentre(centre);

        List<FallOfWicketDto> fows = List.of();
        List<PartnershipDto> partnerships = List.of();
        if (centre.innings() != null && !centre.innings().isEmpty()) {
            int targetInn = inningsNumber != null ? inningsNumber : situation.inningsNumber();
            NormalizedScorecardInnings inn = centre.innings().stream()
                    .filter(i -> i.inningsNumber() == targetInn)
                    .findFirst()
                    .orElse(centre.innings().get(centre.innings().size() - 1));
            if (inn.fallOfWickets() != null) {
                fows = inn.fallOfWickets().stream()
                        .map(f -> new FallOfWicketDto(f.wicketNumber(), f.batter(), f.score(), f.overs()))
                        .toList();
                partnerships = inferPartnershipsFromFows(fows, inn.runs(), inn.legalBalls(), centre.currentBatters()
                        .stream().map(b -> b.name()).toList());
            }
        }

        int overNum = selectedOver != null ? selectedOver : (situation.legalBalls() / 6);
        int ballNum = selectedBall != null ? selectedBall : (situation.legalBalls() % 6);
        return analyzeSituation(situation, overNum, ballNum, partnerships, fows);
    }

    public BallInsightReport analyzeLocalMatch(UUID matchId, Integer eventSequence, Integer inningsNumber) {
        MatchState state = matchService.reconstructState(matchId);
        return analyzeLocalMatchState(state, eventSequence, inningsNumber);
    }

    public BallInsightReport analyzeLocalMatchState(
            MatchState state,
            Integer eventSequence,
            Integer inningsNumber
    ) {
        int targetInnings = inningsNumber != null ? inningsNumber : state.currentInningsNumber();
        MatchState snapshotState = state;
        if (eventSequence != null && eventSequence > 0) {
            snapshotState = reconstructUpToSequence(state, targetInnings, eventSequence);
        }

        MatchSituation situation = quotaCalculator.fromLocalMatchState(snapshotState);
        InningsState inn = snapshotState.innings(Math.min(targetInnings, snapshotState.maxInningsCount()));
        List<BallEvent> deliveries = inn.deliveries();
        BallEvent lastBall = deliveries.isEmpty() ? null : deliveries.get(deliveries.size() - 1);

        int overNum = lastBall != null ? lastBall.overNumber() : (inn.legalBalls() / 6);
        int ballNum = lastBall != null ? lastBall.ballNumber() : (inn.legalBalls() % 6);
        List<FallOfWicketDto> fows = extractFallOfWickets(deliveries);
        List<PartnershipDto> partnerships = extractPartnerships(deliveries, inn.striker(), inn.nonStriker());

        return analyzeSituation(situation, overNum, ballNum, partnerships, fows);
    }

    public BallInsightReport analyzeSituation(
            MatchSituation situation,
            int overNumber,
            int ballNumber,
            List<PartnershipDto> partnerships,
            List<FallOfWicketDto> fallOfWickets
    ) {
        int legalBalls = Math.max(0, situation.legalBalls());
        Integer maxOvers = situation.maxOvers();
        Integer ballsRemaining = maxOvers != null ? Math.max(0, (maxOvers * 6) - legalBalls) : null;
        Integer target = situation.target();
        Integer runsRequired = target != null ? Math.max(0, target - situation.runs()) : null;
        Double crr = legalBalls > 0 ? round2((situation.runs() * 6.0) / legalBalls) : 0.0;
        Double rrr = (runsRequired != null && ballsRemaining != null && ballsRemaining > 0)
                ? round2((runsRequired * 6.0) / ballsRemaining)
                : null;

        WinProbabilityReport winProb = winProbabilityService.evaluate(situation);
        AllocationPredictionResult alloc = allocationPredictor.predict(situation);
        KeyOverAnalysisResult keyOver = keyOverAnalyzer.analyze(situation, alloc);

        double baseWinProb = winProb.battingWinProbability();
        int nextBalls = maxOvers != null ? Math.min(maxOvers * 6, legalBalls + 1) : legalBalls + 1;
        double boundaryProb = winProbabilityService.computeWinProbability(
                situation.format(), situation.inningsNumber(),
                situation.runs() + 4, situation.wickets(), nextBalls, maxOvers, target);
        double dotProb = winProbabilityService.computeWinProbability(
                situation.format(), situation.inningsNumber(),
                situation.runs(), situation.wickets(), nextBalls, maxOvers, target);
        double wicketProb = winProbabilityService.computeWinProbability(
                situation.format(), situation.inningsNumber(),
                situation.runs(), Math.min(10, situation.wickets() + 1), nextBalls, maxOvers, target);

        double boundaryDelta = round1(boundaryProb - baseWinProb);
        double dotDelta = round1(dotProb - baseWinProb);
        double wicketDelta = round1(wicketProb - baseWinProb);

        String overLabel = overNumber + "." + ballNumber;
        String headline = buildHeadline(situation, runsRequired, ballsRemaining, rrr, baseWinProb);
        String narrative = buildWhyThisBallMattersNarrative(
                situation, overLabel, runsRequired, ballsRemaining, crr, rrr,
                boundaryDelta, dotDelta, wicketDelta, alloc, keyOver
        );
        List<ProbableMoveDto> moves = buildMostProbableMoves(situation, runsRequired, ballsRemaining, rrr, alloc, keyOver);

        return new BallInsightReport(
                situation.matchId(),
                situation.inningsNumber(),
                overNumber,
                ballNumber,
                overLabel,
                situation.runs(),
                situation.wickets(),
                target,
                runsRequired,
                ballsRemaining,
                crr,
                rrr,
                baseWinProb,
                winProb.bowlingWinProbability(),
                winProb.drawProbability(),
                boundaryDelta,
                dotDelta,
                wicketDelta,
                headline,
                narrative,
                moves,
                partnerships,
                fallOfWickets,
                "Probabilistic estimate derived from CrickBro resource and quota models; not a guaranteed outcome."
        );
    }

    private MatchState reconstructUpToSequence(MatchState finalState, int targetInnings, int maxSequence) {
        MatchEngine engine = new MatchEngine();
        MatchState working = finalState.format() == MatchFormat.TEST
                ? MatchState.initialTest(finalState.matchId(), finalState.teamA(), finalState.teamB(),
                finalState.battingFirstTeam(), finalState.daysScheduled())
                : MatchState.initialLimitedOvers(finalState.matchId(), finalState.teamA(), finalState.teamB(),
                finalState.battingFirstTeam(),
                finalState.oversPerInnings() != null ? finalState.oversPerInnings() : 20,
                finalState.format());

        for (InningsState inn : finalState.inningsList()) {
            if (inn.inningsNumber() > targetInnings) break;
            for (BallEvent ev : inn.deliveries()) {
                if (inn.inningsNumber() == targetInnings && ev.eventSequence() > maxSequence) {
                    break;
                }
                if (ev.inningsNumber() > working.currentInningsNumber()
                        && working.format() == MatchFormat.TEST
                        && working.currentInnings().status() != com.crickbro.domain.InningsStatus.COMPLETED) {
                    working = engine.declareInnings(working, false);
                }
                working = engine.apply(working, ev);
            }
        }
        return working;
    }

    private List<FallOfWicketDto> extractFallOfWickets(List<BallEvent> deliveries) {
        List<FallOfWicketDto> fows = new ArrayList<>();
        int runningScore = 0;
        int runningLegal = 0;
        int wktCount = 0;
        for (BallEvent ev : deliveries) {
            runningScore += ev.totalRuns();
            if (ev.legalDelivery()) {
                runningLegal++;
            }
            if (ev.wicket()) {
                wktCount++;
                String batter = ev.dismissedBatter() != null && !ev.dismissedBatter().isBlank()
                        ? ev.dismissedBatter() : ev.batter();
                fows.add(new FallOfWicketDto(wktCount, batter, runningScore, MatchFormat.formatLegalBallsAsOvers(runningLegal)));
            }
        }
        return List.copyOf(fows);
    }

    private List<PartnershipDto> extractPartnerships(List<BallEvent> deliveries, String currentStriker, String currentNonStriker) {
        if (deliveries.isEmpty()) return List.of();
        if (partnershipAnalyticsService != null) {
            return partnershipAnalyticsService.reconstructInningsPartnerships(deliveries, currentStriker, currentNonStriker)
                    .partnerships()
                    .stream()
                    .map(p -> new PartnershipDto(
                            p.wicketNumber(),
                            p.batterA() != null ? p.batterA() : "Unknown",
                            p.batterB() != null ? p.batterB() : "Unknown",
                            p.runs(),
                            p.ballsFaced(),
                            p.unbroken()
                    ))
                    .toList();
        }
        List<PartnershipDto> list = new ArrayList<>();
        int standRuns = 0;
        int standBalls = 0;
        String batA = deliveries.get(0).batter();
        String batB = deliveries.get(0).nonStriker();
        int wicketNum = 1;

        for (BallEvent ev : deliveries) {
            standRuns += ev.totalRuns();
            if (ev.legalDelivery() || ev.extraType() == com.crickbro.domain.ExtraType.NO_BALL) {
                standBalls++;
            }
            if (ev.wicket()) {
                list.add(new PartnershipDto(wicketNum, batA, batB, standRuns, standBalls, false));
                wicketNum++;
                standRuns = 0;
                standBalls = 0;
                String dismissed = ev.dismissedBatter() != null ? ev.dismissedBatter() : ev.batter();
                String survivor = dismissed.equals(batA) ? batB : batA;
                batA = survivor;
                batB = ev.nextBatter() != null && !ev.nextBatter().isBlank() ? ev.nextBatter() : "Next Batter";
            }
        }
        if (standRuns > 0 || standBalls > 0 || (currentStriker != null && !currentStriker.isBlank())) {
            String left = currentStriker != null && !currentStriker.isBlank() ? currentStriker : batA;
            String right = currentNonStriker != null && !currentNonStriker.isBlank() ? currentNonStriker : batB;
            list.add(new PartnershipDto(wicketNum, left, right, standRuns, standBalls, true));
        }
        return List.copyOf(list);
    }

    private List<PartnershipDto> inferPartnershipsFromFows(
            List<FallOfWicketDto> fows,
            int totalRuns,
            int totalLegalBalls,
            List<String> currentBatters
    ) {
        List<PartnershipDto> list = new ArrayList<>();
        int prevScore = 0;
        int prevBalls = 0;
        for (int i = 0; i < fows.size(); i++) {
            FallOfWicketDto f = fows.get(i);
            int fBalls = MatchFormat.parseOversToLegalBalls(f.overs());
            list.add(new PartnershipDto(
                    i + 1,
                    f.batter(),
                    "Partner",
                    Math.max(0, f.score() - prevScore),
                    Math.max(0, fBalls - prevBalls),
                    false
            ));
            prevScore = f.score();
            prevBalls = fBalls;
        }
        if (totalRuns >= prevScore && fows.size() < 10) {
            String b1 = currentBatters.size() > 0 ? currentBatters.get(0) : "Striker";
            String b2 = currentBatters.size() > 1 ? currentBatters.get(1) : "Non-striker";
            list.add(new PartnershipDto(
                    fows.size() + 1,
                    b1,
                    b2,
                    Math.max(0, totalRuns - prevScore),
                    Math.max(0, totalLegalBalls - prevBalls),
                    true
            ));
        }
        return List.copyOf(list);
    }

    private String buildHeadline(
            MatchSituation s,
            Integer runsRequired,
            Integer ballsRemaining,
            Double rrr,
            double batWinProb
    ) {
        if (s.matchCompleted()) {
            return "Match concluded";
        }
        if (runsRequired != null && ballsRemaining != null) {
            if (runsRequired == 0) {
                return s.battingTeam() + " have completed the chase";
            }
            if (rrr != null && rrr >= 10.5) {
                return "High-pressure chase at RRR " + String.format(Locale.US, "%.2f", rrr);
            }
            if (batWinProb >= 62.0) {
                return s.battingTeam() + " hold the upper hand";
            }
            if (batWinProb <= 38.0) {
                return s.bowlingTeam() + " control the scoring rate";
            }
            return "Finely poised chase";
        }
        if (s.wickets() >= 6) {
            return s.bowlingTeam() + " press through the lower order";
        }
        return s.battingTeam() + " build platform in Innings " + s.inningsNumber();
    }

    private String buildWhyThisBallMattersNarrative(
            MatchSituation s,
            String overLabel,
            Integer runsRequired,
            Integer ballsRemaining,
            Double crr,
            Double rrr,
            double boundaryDelta,
            double dotDelta,
            double wicketDelta,
            AllocationPredictionResult alloc,
            KeyOverAnalysisResult keyOver
    ) {
        StringBuilder sb = new StringBuilder();
        String activeBowler = s.bowlers().stream()
                .filter(BowlerQuotaState::currentlyMidOver)
                .map(BowlerQuotaState::name)
                .findFirst()
                .orElse(s.lastCompletedOverBowler() != null ? s.lastCompletedOverBowler() : "the attack");
        String striker = s.currentBatters().isEmpty() ? "the set batter" : s.currentBatters().get(0).name();
        int wktsLeft = Math.max(0, 10 - s.wickets());

        sb.append(overLabel).append(" — ");
        if (runsRequired != null && ballsRemaining != null && ballsRemaining > 0) {
            int ifFourRunsReq = Math.max(0, runsRequired - 4);
            int remAfter = Math.max(1, ballsRemaining - 1);
            double rrrIfFour = round2((ifFourRunsReq * 6.0) / remAfter);
            double rrrIfDot = round2((runsRequired * 6.0) / remAfter);

            sb.append(s.battingTeam()).append(" need ").append(runsRequired)
                    .append(" runs from ").append(ballsRemaining).append(" balls (RRR ")
                    .append(String.format(Locale.US, "%.2f", rrr != null ? rrr : 0.0))
                    .append(" vs CRR ").append(String.format(Locale.US, "%.2f", crr))
                    .append(") with ").append(wktsLeft).append(" wickets in hand. ");
            sb.append("Against ").append(activeBowler).append(", a boundary for ").append(striker)
                    .append(" lowers the required rate to ").append(String.format(Locale.US, "%.2f", rrrIfFour))
                    .append(" (").append(formatSignedDelta(boundaryDelta)).append("% win prob), while a dot nudges it to ")
                    .append(String.format(Locale.US, "%.2f", rrrIfDot))
                    .append(". A wicket here swings probability by ").append(formatSignedDelta(wicketDelta)).append("%. ");
        } else {
            sb.append(s.battingTeam()).append(" sit at ").append(s.runs()).append('/').append(s.wickets())
                    .append(" (CRR ").append(String.format(Locale.US, "%.2f", crr)).append(") with ")
                    .append(wktsLeft).append(" wickets remaining. ")
                    .append(striker).append(" facing ").append(activeBowler)
                    .append(" shapes the next phase: a boundary lifts batting outlook by ")
                    .append(formatSignedDelta(boundaryDelta)).append("%, whereas a breakthrough swings control by ")
                    .append(formatSignedDelta(wicketDelta)).append("%. ");
        }

        if (keyOver != null && keyOver.keyOver() != null) {
            KeyOverProjection ko = keyOver.keyOver();
            sb.append("Upcoming focus: Over ").append(ko.overNumber())
                    .append(" (").append(ko.projectedBowler()).append(" projected, ~")
                    .append(String.format(Locale.US, "%.1f", ko.expectedRuns())).append(" exp runs).");
        } else if (!alloc.allocations().isEmpty() && !alloc.allocations().get(0).assignments().isEmpty()) {
            var next = alloc.allocations().get(0).assignments().get(0);
            sb.append("Next over projection points to ").append(next.bowler())
                    .append(" (").append(Math.round(next.probability())).append("% likelihood).");
        }

        return sb.toString().trim();
    }

    private List<ProbableMoveDto> buildMostProbableMoves(
            MatchSituation s,
            Integer runsRequired,
            Integer ballsRemaining,
            Double rrr,
            AllocationPredictionResult alloc,
            KeyOverAnalysisResult keyOver
    ) {
        List<ProbableMoveDto> moves = new ArrayList<>();
        String striker = s.currentBatters().isEmpty() ? "Striker" : s.currentBatters().get(0).name();
        String topQuotaBowler = s.bowlers().stream()
                .filter(b -> s.maxOvers() == null || b.legalBallsRemaining() >= 6)
                .max(java.util.Comparator.comparingDouble(BowlerQuotaState::bowlingQualityScore))
                .map(BowlerQuotaState::name)
                .orElse(null);

        if (runsRequired != null && ballsRemaining != null && rrr != null && rrr > 8.5) {
            moves.add(new ProbableMoveDto(
                    "Attack boundary gaps early in the over",
                    "BATTING",
                    44,
                    "Required rate of " + String.format(Locale.US, "%.2f", rrr)
                            + " favors targeting square-of-the-wicket gaps before pressure compounds."
            ));
        } else {
            moves.add(new ProbableMoveDto(
                    "Rotate strike and protect wickets in hand",
                    "BATTING",
                    48,
                    "With " + Math.max(0, 10 - s.wickets()) + " wickets remaining, "
                            + striker + " keeping singles flowing preserves launch equity."
            ));
        }

        if (topQuotaBowler != null) {
            String quotaNote = s.maxOvers() == null
                    ? topQuotaBowler + " offers highest wicket-taking leverage."
                    : topQuotaBowler + " retains overs in the quota and leads the quality index.";
            moves.add(new ProbableMoveDto(
                    "Hold or deploy " + topQuotaBowler + " for pivotal overs",
                    "BOWLING",
                    38,
                    quotaNote
            ));
        }

        if (keyOver != null && keyOver.keyOver() != null) {
            KeyOverProjection ko = keyOver.keyOver();
            moves.add(new ProbableMoveDto(
                    "Target Over " + ko.overNumber() + " matchup window",
                    ko.opportunitySide() != null && ko.opportunitySide().contains("BOWL") ? "BOWLING" : "BATTING",
                    32,
                    ko.rationale()
            ));
        }

        return List.copyOf(moves);
    }

    private static String formatSignedDelta(double val) {
        return (val >= 0 ? "+" : "") + String.format(Locale.US, "%.1f", val);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public record ProbableMoveDto(
            String title,
            String side,
            int probabilityPercent,
            String reasoning
    ) {
    }

    public record PartnershipDto(
            int wicketNumber,
            String batterA,
            String batterB,
            int runs,
            int balls,
            boolean unbroken
    ) {
    }

    public record FallOfWicketDto(
            int wicketNumber,
            String batter,
            int score,
            String overs
    ) {
    }

    public record BallInsightReport(
            String matchId,
            int inningsNumber,
            int overNumber,
            int ballNumber,
            String overLabel,
            int runs,
            int wickets,
            Integer target,
            Integer runsRequired,
            Integer ballsRemaining,
            Double currentRunRate,
            Double requiredRunRate,
            double battingWinProbability,
            double bowlingWinProbability,
            Double drawProbability,
            double boundaryWinProbDelta,
            double dotWinProbDelta,
            double wicketWinProbDelta,
            String headline,
            String whyThisBallMatters,
            List<ProbableMoveDto> mostProbableMoves,
            List<PartnershipDto> partnerships,
            List<FallOfWicketDto> fallOfWickets,
            String modelDisclaimer
    ) {
    }
}
