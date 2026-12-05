package com.crickbro.domain;

public record BowlerFigures(
        String name,
        int legalBalls,
        int runsConceded,
        int wickets,
        int wides,
        int noBalls
) {
    public static BowlerFigures initial(String name) {
        return new BowlerFigures(name, 0, 0, 0, 0, 0);
    }

    public String overs() {
        return Overs.of(legalBalls).format();
    }

    public BowlerFigures recordDelivery(
            boolean legalDelivery,
            int runsChargedToBowler,
            boolean bowlerWicket,
            int wideRuns,
            int noBallCount
    ) {
        return new BowlerFigures(
                name,
                legalBalls + (legalDelivery ? 1 : 0),
                runsConceded + runsChargedToBowler,
                wickets + (bowlerWicket ? 1 : 0),
                wides + wideRuns,
                noBalls + noBallCount
        );
    }
}
