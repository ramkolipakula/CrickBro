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
        Integer targetRuns,
        String striker,
        String nonStriker,
        String currentBowler,
        Map<String, BatterScore> batters,
        Map<String, BowlerFigures> bowlers,
        List<String> dismissedBatters,
        List<BallEvent> deliveries
) {
    public static InningsState empty(int inningsNumber, String battingTeam, String bowlingTeam, Integer targetRuns) {
        return new InningsState(
                inningsNumber,
                battingTeam,
                bowlingTeam,
                InningsStatus.NOT_STARTED,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                targetRuns,
                null,
                null,
                null,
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
                inningsNumber,
                battingTeam,
                bowlingTeam,
                status,
                totalRuns,
                wickets,
                legalBalls,
                wides,
                noBalls,
                byes,
                legByes,
                newTargetRuns,
                striker,
                nonStriker,
                currentBowler,
                new LinkedHashMap<>(batters),
                new LinkedHashMap<>(bowlers),
                List.copyOf(dismissedBatters),
                List.copyOf(deliveries)
        );
    }
}
