package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBowlerLine;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.BowlerFigures;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.InningsProgressionPoint;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class BowlingQuotaCalculator {

    public MatchSituation fromMatchCentre(NormalizedMatchCentre centre) {
        MatchFormat format = centre.summary().format();
        Integer maxOvers = centre.maxOvers() != null ? centre.maxOvers() : format.maxOversPerInnings();
        Integer maxBowlerOvers = format.maxOversPerBowler() != null
                ? format.maxOversPerBowler()
                : (maxOvers != null ? Math.max(1, maxOvers / 5) : null);

        List<BowlerQuotaState> quotas = new ArrayList<>();
        for (NormalizedBowlerLine bw : centre.bowlingQuota()) {
            Integer bowlerCap = bw.maxOversAllowed() != null ? bw.maxOversAllowed() : maxBowlerOvers;
            int remBalls = bw.legalBallsRemaining() != null
                    ? bw.legalBallsRemaining()
                    : (bowlerCap != null ? Math.max(0, bowlerCap * 6 - bw.legalBalls()) : 0);
            boolean midOver = bw.legalBalls() % 6 != 0;
            double quality = computeBowlerQualityScore(format, bw.legalBalls(), bw.economy(), bw.wickets());
            quotas.add(new BowlerQuotaState(
                    bw.name(),
                    bw.legalBalls(),
                    bw.overs(),
                    bowlerCap,
                    remBalls,
                    bowlerCap != null ? MatchFormat.formatLegalBallsAsOvers(remBalls) : "Unlimited",
                    bw.runsConceded(),
                    bw.wickets(),
                    bw.economy(),
                    quality,
                    midOver
            ));
        }

        List<BatterContext> batters = centre.currentBatters().stream()
                .map(b -> new BatterContext(b.name(), b.runs(), b.balls(), b.strikeRate()))
                .toList();

        String lastCompletedOverBowler = centre.currentBowler() != null && !centre.bowlingQuota().isEmpty()
                ? centre.currentBowler().name()
                : null;

        List<InningsProgressionPoint> history = List.of(
                new InningsProgressionPoint(
                        centre.overs() + " ov",
                        centre.legalBalls() / 6,
                        centre.runs(),
                        centre.wickets(),
                        centre.legalBalls()
                )
        );

        return new MatchSituation(
                centre.summary().matchId(),
                centre.summary().name(),
                format,
                centre.currentInningsNumber() != null ? centre.currentInningsNumber() : 1,
                centre.battingTeam(),
                centre.bowlingTeam(),
                centre.runs(),
                centre.wickets(),
                centre.legalBalls(),
                maxOvers,
                centre.target(),
                centre.runsRequired(),
                centre.currentRunRate(),
                centre.requiredRunRate(),
                centre.summary().matchEnded(),
                lastCompletedOverBowler,
                List.copyOf(quotas),
                batters,
                history,
                centre.dataSource()
        );
    }

    public MatchSituation fromLocalMatchState(MatchState state) {
        InningsState inn = state.currentInnings();
        MatchFormat format = state.format();
        Integer maxOvers = state.oversPerInnings();
        Integer maxBowlerOvers = format.maxOversPerBowler() != null
                ? format.maxOversPerBowler()
                : (maxOvers != null ? Math.max(1, maxOvers / 5) : null);

        List<BowlerQuotaState> quotas = new ArrayList<>();
        for (BowlerFigures bw : inn.bowlers().values()) {
            Integer remBalls = maxBowlerOvers != null ? Math.max(0, maxBowlerOvers * 6 - bw.legalBalls()) : null;
            double eco = bw.legalBalls() > 0
                    ? Math.round((bw.runsConceded() * 600.0) / bw.legalBalls()) / 100.0
                    : (format == MatchFormat.TEST ? 3.5 : (format == MatchFormat.ODI ? 5.5 : 8.5));
            double quality = computeBowlerQualityScore(format, bw.legalBalls(), eco, bw.wickets());
            quotas.add(new BowlerQuotaState(
                    bw.name(),
                    bw.legalBalls(),
                    bw.overs(),
                    maxBowlerOvers,
                    remBalls != null ? remBalls : 0,
                    remBalls != null ? MatchFormat.formatLegalBallsAsOvers(remBalls) : "Unlimited",
                    bw.runsConceded(),
                    bw.wickets(),
                    eco,
                    quality,
                    bw.legalBalls() % 6 != 0
            ));
        }

        List<BatterContext> currentBatters = new ArrayList<>();
        if (inn.striker() != null && inn.batters().containsKey(inn.striker())) {
            var b = inn.batters().get(inn.striker());
            double sr = b.ballsFaced() > 0 ? Math.round((b.runs() * 1000.0) / b.ballsFaced()) / 10.0 : 120.0;
            currentBatters.add(new BatterContext(b.name(), b.runs(), b.ballsFaced(), sr));
        }
        if (inn.nonStriker() != null && inn.batters().containsKey(inn.nonStriker())) {
            var b = inn.batters().get(inn.nonStriker());
            double sr = b.ballsFaced() > 0 ? Math.round((b.runs() * 1000.0) / b.ballsFaced()) / 10.0 : 120.0;
            currentBatters.add(new BatterContext(b.name(), b.runs(), b.ballsFaced(), sr));
        }

        List<InningsProgressionPoint> history = buildProgressionFromDeliveries(inn.deliveries());

        Integer target = state.target();
        Integer runsRequired = (target != null && (format == MatchFormat.TEST ? inn.inningsNumber() == 4 : inn.inningsNumber() == 2))
                ? Math.max(0, target - inn.totalRuns())
                : null;
        Integer ballsRemaining = maxOvers != null ? Math.max(0, maxOvers * 6 - inn.legalBalls()) : null;
        Double crr = inn.legalBalls() > 0 ? Math.round((inn.totalRuns() * 600.0) / inn.legalBalls()) / 100.0 : 0.0;
        Double rrr = (runsRequired != null && ballsRemaining != null && ballsRemaining > 0)
                ? Math.round((runsRequired * 600.0) / ballsRemaining) / 100.0
                : null;

        return new MatchSituation(
                state.matchId().toString(),
                state.teamA() + " vs " + state.teamB(),
                format,
                inn.inningsNumber(),
                inn.battingTeam(),
                inn.bowlingTeam(),
                inn.totalRuns(),
                inn.wickets(),
                inn.legalBalls(),
                maxOvers,
                target,
                runsRequired,
                crr,
                rrr,
                state.status() == MatchStatus.COMPLETED,
                inn.currentBowler(),
                List.copyOf(quotas),
                List.copyOf(currentBatters),
                history,
                "LOCAL_ENGINE"
        );
    }

    public static double computeBowlerQualityScore(int legalBallsBowled, double economy, int wickets) {
        return computeBowlerQualityScore(MatchFormat.T20, legalBallsBowled, economy, wickets);
    }

    public static double computeBowlerQualityScore(MatchFormat format, int legalBallsBowled, double economy, int wickets) {
        if (legalBallsBowled <= 0) {
            return -1.2; // Unproven XI / no deliveries bowled yet (must not beat moderate proven bowlers)
        }
        double parEco = format == MatchFormat.TEST ? 3.5 : (format == MatchFormat.ODI ? 5.8 : 8.8);
        double ecoSlope = format == MatchFormat.TEST ? 0.9 : 0.8;
        double wicketWeight = format == MatchFormat.TEST ? 1.8 : (format == MatchFormat.ODI ? 2.0 : 2.2);
        double effectiveEco = economy > 0 ? economy : parEco;
        double ecoComponent = (parEco - effectiveEco) * ecoSlope;
        double wicketRatePerOver = (wickets * 6.0) / legalBallsBowled;
        double wicketComponent = wicketRatePerOver * wicketWeight;
        double sampleWeight = Math.min(1.0, legalBallsBowled / 12.0);
        return Math.round((ecoComponent + wicketComponent) * sampleWeight * 100.0) / 100.0;
    }

    private List<InningsProgressionPoint> buildProgressionFromDeliveries(List<BallEvent> deliveries) {
        if (deliveries.isEmpty()) {
            return List.of();
        }
        List<InningsProgressionPoint> points = new ArrayList<>();
        int runs = 0;
        int wickets = 0;
        int legalBalls = 0;
        for (int i = 0; i < deliveries.size(); i++) {
            BallEvent d = deliveries.get(i);
            runs += d.totalRuns();
            if (d.wicket()) wickets++;
            if (d.legalDelivery()) legalBalls++;
            boolean endOfOver = d.legalDelivery() && (legalBalls % 6 == 0);
            boolean isLast = (i == deliveries.size() - 1);
            if (endOfOver || isLast) {
                points.add(new InningsProgressionPoint(
                        MatchFormat.formatLegalBallsAsOvers(legalBalls) + " ov",
                        (legalBalls + 5) / 6,
                        runs,
                        wickets,
                        legalBalls
                ));
            }
        }
        return List.copyOf(points);
    }
}
