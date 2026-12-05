package com.crickbro.domain;

import java.time.Instant;
import java.util.UUID;

public record BallEvent(
        UUID eventId,
        String idempotencyKey,
        UUID matchId,
        int inningsNumber,
        int eventSequence,
        int overNumber,
        int ballNumber,
        String batter,
        String nonStriker,
        String bowler,
        int batterRuns,
        int extras,
        ExtraType extraType,
        int totalRuns,
        boolean legalDelivery,
        boolean wicket,
        DismissalType dismissalType,
        String dismissedBatter,
        String nextBatter,
        Instant eventTimestamp
) {
    public BallEvent withNormalizedPosition(int newOverNumber, int newBallNumber, int newTotalRuns, boolean newLegalDelivery) {
        return new BallEvent(
                eventId,
                idempotencyKey,
                matchId,
                inningsNumber,
                eventSequence,
                newOverNumber,
                newBallNumber,
                batter,
                nonStriker,
                bowler,
                batterRuns,
                extras,
                extraType,
                newTotalRuns,
                newLegalDelivery,
                wicket,
                dismissalType,
                dismissedBatter,
                nextBatter,
                eventTimestamp
        );
    }
}
