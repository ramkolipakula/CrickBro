package com.crickbro.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record InningsState(
        int inningsNumber,
        String battingTeam,
        String bowlingTeam,
        InningsStatus status,
        int totalRuns,
        int wickets,
        int legalBalls,
        int wides,
        int noBalls,
        int byes,
        int legByes,
        int penaltyRuns,
        boolean declared,
        boolean forfeited,
        boolean followOn,
        Integer targetRuns,
        String striker,
        String nonStriker,
        String currentBowler,
        Map<String, BatterScore> batters,
        Map<String, BowlerFigures> bowlers,
        List<String> dismissedBatters,
        List<BallEvent> deliveries
) {
    public InningsState(
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            InningsStatus status,
            int totalRuns,
            int wickets,
            int legalBalls,
            int wides,
            int noBalls,
            int byes,
            int legByes,
            Integer targetRuns,
            String striker,
            String nonStriker,
            String currentBowler,
            Map<String, BatterScore> batters,
            Map<String, BowlerFigures> bowlers,
            List<String> dismissedBatters,
            List<BallEvent> deliveries
    ) {
        this(
                inningsNumber, battingTeam, bowlingTeam, status,
                totalRuns, wickets, legalBalls, wides, noBalls, byes, legByes, 0,
                false, false, false, targetRuns,
                striker, nonStriker, currentBowler,
                batters, bowlers, dismissedBatters, deliveries
        );
    }

    public static InningsState empty(int inningsNumber, String battingTeam, String bowlingTeam, Integer targetRuns) {
        return new InningsState(
                inningsNumber,
                battingTeam,
                bowlingTeam,
                InningsStatus.NOT_STARTED,
                0, 0, 0, 0, 0, 0, 0, 0,
                false, false, false,
                targetRuns,
                null, null, null,
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyList(),
                Collections.emptyList()
        );
    }

    public Overs overs() {
        return Overs.of(legalBalls);
    }

    public String oversFormatted() {
        return overs().format();
    }

    public InningsState withTargetRuns(Integer newTargetRuns) {
        return new InningsState(
                inningsNumber, battingTeam, bowlingTeam, status,
                totalRuns, wickets, legalBalls, wides, noBalls, byes, legByes, penaltyRuns,
                declared, forfeited, followOn, newTargetRuns,
                striker, nonStriker, currentBowler,
                new LinkedHashMap<>(batters),
                new LinkedHashMap<>(bowlers),
                List.copyOf(dismissedBatters),
                List.copyOf(deliveries)
        );
    }

    public InningsState withTeamsAndFollowOn(String newBattingTeam, String newBowlingTeam, boolean isFollowOn) {
        return new InningsState(
                inningsNumber, newBattingTeam, newBowlingTeam, status,
                totalRuns, wickets, legalBalls, wides, noBalls, byes, legByes, penaltyRuns,
                declared, forfeited, isFollowOn, targetRuns,
                striker, nonStriker, currentBowler,
                new LinkedHashMap<>(batters),
                new LinkedHashMap<>(bowlers),
                List.copyOf(dismissedBatters),
                List.copyOf(deliveries)
        );
    }

    public InningsState markDeclared() {
        return new InningsState(
                inningsNumber, battingTeam, bowlingTeam, InningsStatus.COMPLETED,
                totalRuns, wickets, legalBalls, wides, noBalls, byes, legByes, penaltyRuns,
                true, forfeited, followOn, targetRuns,
                striker, nonStriker, currentBowler,
                new LinkedHashMap<>(batters),
                new LinkedHashMap<>(bowlers),
                List.copyOf(dismissedBatters),
                List.copyOf(deliveries)
        );
    }

    public InningsState markCompleted() {
        return new InningsState(
                inningsNumber, battingTeam, bowlingTeam, InningsStatus.COMPLETED,
                totalRuns, wickets, legalBalls, wides, noBalls, byes, legByes, penaltyRuns,
                declared, forfeited, followOn, targetRuns,
                striker, nonStriker, currentBowler,
                new LinkedHashMap<>(batters),
                new LinkedHashMap<>(bowlers),
                List.copyOf(dismissedBatters),
                List.copyOf(deliveries)
        );
    }
}
