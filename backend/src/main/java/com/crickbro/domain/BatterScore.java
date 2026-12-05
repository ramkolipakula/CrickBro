package com.crickbro.domain;

public record BatterScore(
        String name,
        int runs,
        int ballsFaced,
        int fours,
        int sixes,
        boolean out,
        DismissalType dismissalType
) {
    public static BatterScore initial(String name) {
        return new BatterScore(name, 0, 0, 0, 0, false, null);
    }

    public BatterScore recordDelivery(int batterRuns, boolean countsAsBallFaced) {
        return new BatterScore(
                name,
                runs + batterRuns,
                ballsFaced + (countsAsBallFaced ? 1 : 0),
                fours + (batterRuns == 4 ? 1 : 0),
                sixes + (batterRuns == 6 ? 1 : 0),
                out,
                dismissalType
        );
    }

    public BatterScore markOut(DismissalType type) {
        return new BatterScore(name, runs, ballsFaced, fours, sixes, true, type);
    }
}
