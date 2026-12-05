package com.crickbro.domain;

import java.util.UUID;

public record MatchState(
        UUID matchId,
        String teamA,
        String teamB,
        String battingFirstTeam,
        int oversPerInnings,
        MatchStatus status,
        int currentInningsNumber,
        InningsState innings1,
        InningsState innings2,
        String winnerTeam,
        String resultSummary,
        int appliedEventCount
) {
    public static MatchState initial(UUID matchId, String teamA, String teamB, String battingFirstTeam, int oversPerInnings) {
        String bowlingFirstTeam = battingFirstTeam.equals(teamA) ? teamB : teamA;
        return new MatchState(
                matchId,
                teamA,
                teamB,
                battingFirstTeam,
                oversPerInnings,
                MatchStatus.CREATED,
                1,
                InningsState.empty(1, battingFirstTeam, bowlingFirstTeam, null),
                InningsState.empty(2, bowlingFirstTeam, battingFirstTeam, null),
                null,
                null,
                0
        );
    }

    public InningsState currentInnings() {
        return currentInningsNumber == 1 ? innings1 : innings2;
    }

    public Integer target() {
        return innings2.targetRuns();
    }
}
