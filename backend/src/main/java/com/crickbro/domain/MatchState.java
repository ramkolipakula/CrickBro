package com.crickbro.domain;

import com.crickbro.cricketdata.MatchFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record MatchState(
        UUID matchId,
        String teamA,
        String teamB,
        String battingFirstTeam,
        MatchFormat format,
        Integer oversPerInnings,
        Integer daysScheduled,
        MatchStatus status,
        MatchOutcomeType outcomeType,
        int currentInningsNumber,
        boolean followOnEnforced,
        List<InningsState> inningsList,
        String winnerTeam,
        String resultSummary,
        int appliedEventCount
) {
    /**
     * Backwards-compatible constructor for 2-innings limited-overs matches.
     */
    public MatchState(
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
        this(
                matchId, teamA, teamB, battingFirstTeam,
                oversPerInnings <= 20 ? MatchFormat.T20 : MatchFormat.ODI,
                oversPerInnings,
                null,
                status,
                status == MatchStatus.COMPLETED
                        ? (winnerTeam == null && resultSummary != null && resultSummary.toLowerCase().contains("tie")
                        ? MatchOutcomeType.TIE : MatchOutcomeType.WIN)
                        : MatchOutcomeType.IN_PROGRESS,
                currentInningsNumber,
                false,
                List.of(innings1, innings2),
                winnerTeam,
                resultSummary,
                appliedEventCount
        );
    }

    public static MatchState initial(UUID matchId, String teamA, String teamB, String battingFirstTeam, int oversPerInnings) {
        MatchFormat fmt = oversPerInnings <= 20 ? MatchFormat.T20 : MatchFormat.ODI;
        return initialLimitedOvers(matchId, teamA, teamB, battingFirstTeam, oversPerInnings, fmt);
    }

    public static MatchState initialLimitedOvers(
            UUID matchId,
            String teamA,
            String teamB,
            String battingFirstTeam,
            int oversPerInnings,
            MatchFormat format
    ) {
        String bowlingFirstTeam = battingFirstTeam.equals(teamA) ? teamB : teamA;
        return new MatchState(
                matchId,
                teamA,
                teamB,
                battingFirstTeam,
                format != null ? format : (oversPerInnings <= 20 ? MatchFormat.T20 : MatchFormat.ODI),
                oversPerInnings,
                null,
                MatchStatus.CREATED,
                MatchOutcomeType.IN_PROGRESS,
                1,
                false,
                List.of(
                        InningsState.empty(1, battingFirstTeam, bowlingFirstTeam, null),
                        InningsState.empty(2, bowlingFirstTeam, battingFirstTeam, null)
                ),
                null,
                null,
                0
        );
    }

    public static MatchState initialTest(
            UUID matchId,
            String teamA,
            String teamB,
            String battingFirstTeam,
            Integer daysScheduled
    ) {
        String bowlingFirstTeam = battingFirstTeam.equals(teamA) ? teamB : teamA;
        List<InningsState> fourInnings = new ArrayList<>(4);
        fourInnings.add(InningsState.empty(1, battingFirstTeam, bowlingFirstTeam, null));
        fourInnings.add(InningsState.empty(2, bowlingFirstTeam, battingFirstTeam, null));
        fourInnings.add(InningsState.empty(3, battingFirstTeam, bowlingFirstTeam, null));
        fourInnings.add(InningsState.empty(4, bowlingFirstTeam, battingFirstTeam, null));
        return new MatchState(
                matchId,
                teamA,
                teamB,
                battingFirstTeam,
                MatchFormat.TEST,
                null,
                daysScheduled != null ? daysScheduled : 5,
                MatchStatus.CREATED,
                MatchOutcomeType.IN_PROGRESS,
                1,
                false,
                List.copyOf(fourInnings),
                null,
                null,
                0
        );
    }

    public int maxInningsCount() {
        return inningsList.size();
    }

    public InningsState innings1() {
        return inningsList.get(0);
    }

    public InningsState innings2() {
        return inningsList.get(1);
    }

    public InningsState innings(int number) {
        if (number < 1 || number > inningsList.size()) {
            throw new InvalidMatchStateException("Invalid innings number " + number + " for format " + format);
        }
        return inningsList.get(number - 1);
    }

    public InningsState currentInnings() {
        return innings(currentInningsNumber);
    }

    public Integer target() {
        if (format == MatchFormat.TEST) {
            return inningsList.size() >= 4 ? inningsList.get(3).targetRuns() : null;
        }
        return innings2().targetRuns();
    }
}
