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
        Instant eventTimestamp,
        int widesRuns,
        int noballsRuns,
        int byesRuns,
        int legbyesRuns,
        int penaltyRuns,
        String fielderNames,
        UUID batterPlayerId,
        UUID nonStrikerPlayerId,
        UUID bowlerPlayerId,
        UUID dismissedPlayerId
) {
    public BallEvent(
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
        this(
                eventId, idempotencyKey, matchId, inningsNumber, eventSequence, overNumber, ballNumber,
                batter, nonStriker, bowler, batterRuns, extras, extraType, totalRuns, legalDelivery,
                wicket, dismissalType, dismissedBatter, nextBatter, eventTimestamp,
                extraType == ExtraType.WIDE ? extras : 0,
                extraType == ExtraType.NO_BALL ? Math.min(1, extras) : 0,
                extraType == ExtraType.BYE ? extras : 0,
                extraType == ExtraType.LEG_BYE ? extras : 0,
                extraType == ExtraType.PENALTY ? extras : 0,
                null,
                null, null, null, null
        );
    }

    public int effectiveWidesRuns() {
        return widesRuns > 0 ? widesRuns : (extraType == ExtraType.WIDE ? extras : 0);
    }

    public int effectiveNoballsRuns() {
        return noballsRuns > 0 ? noballsRuns : (extraType == ExtraType.NO_BALL ? Math.min(1, extras) : 0);
    }

    public int effectiveByesRuns() {
        return byesRuns > 0 ? byesRuns : (extraType == ExtraType.BYE ? extras : 0);
    }

    public int effectiveLegbyesRuns() {
        return legbyesRuns > 0 ? legbyesRuns : (extraType == ExtraType.LEG_BYE ? extras : 0);
    }

    public int effectivePenaltyRuns() {
        return penaltyRuns > 0 ? penaltyRuns : (extraType == ExtraType.PENALTY ? extras : 0);
    }

    public BallEvent withNormalizedPosition(int newOverNumber, int newBallNumber, int newTotalRuns, boolean newLegalDelivery) {
        return new BallEvent(
                eventId, idempotencyKey, matchId, inningsNumber, eventSequence,
                newOverNumber, newBallNumber, batter, nonStriker, bowler,
                batterRuns, extras, extraType, newTotalRuns, newLegalDelivery,
                wicket, dismissalType, dismissedBatter, nextBatter, eventTimestamp,
                widesRuns, noballsRuns, byesRuns, legbyesRuns, penaltyRuns, fielderNames,
                batterPlayerId, nonStrikerPlayerId, bowlerPlayerId, dismissedPlayerId
        );
    }

    public BallEvent withPlayerIds(UUID batterPid, UUID nonStrikerPid, UUID bowlerPid, UUID dismissedPid) {
        return new BallEvent(
                eventId, idempotencyKey, matchId, inningsNumber, eventSequence,
                overNumber, ballNumber, batter, nonStriker, bowler,
                batterRuns, extras, extraType, totalRuns, legalDelivery,
                wicket, dismissalType, dismissedBatter, nextBatter, eventTimestamp,
                widesRuns, noballsRuns, byesRuns, legbyesRuns, penaltyRuns, fielderNames,
                batterPid, nonStrikerPid, bowlerPid, dismissedPid
        );
    }
}
