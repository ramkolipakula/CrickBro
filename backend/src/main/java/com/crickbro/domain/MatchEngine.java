package com.crickbro.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure domain service implementing T20 cricket scoring rules.
 * Independent of Spring, HTTP, and JPA layers.
 */
public class MatchEngine {

    public static final int BALLS_PER_OVER = 6;
    public static final int MAX_WICKETS = 10;

    private MatchState state;

    public MatchEngine() {
        this.state = null;
    }

    public MatchEngine(MatchState initialState) {
        this.state = Objects.requireNonNull(initialState, "initialState must not be null");
    }

    public MatchState state() {
        if (state == null) {
            throw new InvalidMatchStateException("MatchEngine has not been initialized with a MatchState");
        }
        return state;
    }

    /**
     * Stateful convenience entry point matching MatchEngine.apply(BallEvent event).
     */
    public MatchState apply(BallEvent event) {
        this.state = apply(state(), event);
        return this.state;
    }

    /**
     * Pure deterministic transition: applies a single BallEvent to a MatchState.
     */
    public MatchState apply(MatchState currentState, BallEvent rawEvent) {
        Objects.requireNonNull(currentState, "currentState must not be null");
        Objects.requireNonNull(rawEvent, "event must not be null");

        if (currentState.status() == MatchStatus.COMPLETED) {
            throw new InvalidMatchStateException("Cannot apply event: match is already completed");
        }
        if (rawEvent.matchId() != null && !rawEvent.matchId().equals(currentState.matchId())) {
            throw new InvalidMatchStateException("Event matchId does not match current match");
        }
        if (rawEvent.inningsNumber() != currentState.currentInningsNumber()) {
            throw new InvalidMatchStateException(
                    "Expected innings " + currentState.currentInningsNumber()
                            + " but received innings " + rawEvent.inningsNumber());
        }

        InningsState innings = currentState.currentInnings();
        if (innings.status() == InningsStatus.COMPLETED) {
            throw new InvalidMatchStateException("Cannot apply event: innings " + innings.inningsNumber() + " is already completed");
        }

        int expectedSequence = innings.deliveries().size() + 1;
        if (rawEvent.eventSequence() != expectedSequence) {
            throw new InvalidMatchStateException(
                    "Expected eventSequence " + expectedSequence + " but received " + rawEvent.eventSequence());
        }

        validateEventRules(rawEvent, innings);

        boolean legalDelivery = rawEvent.extraType().isLegalDelivery();
        int totalRuns = rawEvent.batterRuns() + rawEvent.extras();
        int overNumber = innings.legalBalls() / BALLS_PER_OVER;
        int ballNumber = (innings.legalBalls() % BALLS_PER_OVER) + 1;

        BallEvent normalizedEvent = new BallEvent(
                rawEvent.eventId() != null ? rawEvent.eventId() : UUID.randomUUID(),
                rawEvent.idempotencyKey(),
                currentState.matchId(),
                rawEvent.inningsNumber(),
                rawEvent.eventSequence(),
                overNumber,
                ballNumber,
                rawEvent.batter().trim(),
                rawEvent.nonStriker().trim(),
                rawEvent.bowler().trim(),
                rawEvent.batterRuns(),
                rawEvent.extras(),
                rawEvent.extraType(),
                totalRuns,
                legalDelivery,
                rawEvent.wicket(),
                rawEvent.dismissalType(),
                rawEvent.dismissedBatter() != null ? rawEvent.dismissedBatter().trim() : null,
                rawEvent.nextBatter() != null && !rawEvent.nextBatter().isBlank() ? rawEvent.nextBatter().trim() : null,
                rawEvent.eventTimestamp() != null ? rawEvent.eventTimestamp() : Instant.now()
        );

        int newTotalRuns = innings.totalRuns() + totalRuns;
        int newWickets = innings.wickets() + (normalizedEvent.wicket() ? 1 : 0);
        int newLegalBalls = innings.legalBalls() + (legalDelivery ? 1 : 0);

        int newWides = innings.wides() + (normalizedEvent.extraType() == ExtraType.WIDE ? normalizedEvent.extras() : 0);
        int newNoBalls = innings.noBalls() + (normalizedEvent.extraType() == ExtraType.NO_BALL ? 1 : 0);
        int newByes = innings.byes() + (normalizedEvent.extraType() == ExtraType.BYE ? normalizedEvent.extras() : 0);
        int newLegByes = innings.legByes() + (normalizedEvent.extraType() == ExtraType.LEG_BYE ? normalizedEvent.extras() : 0);

        Map<String, BatterScore> updatedBatters = new LinkedHashMap<>(innings.batters());
        BatterScore strikerScore = updatedBatters.getOrDefault(
                normalizedEvent.batter(), BatterScore.initial(normalizedEvent.batter()));
        BatterScore nonStrikerScore = updatedBatters.getOrDefault(
                normalizedEvent.nonStriker(), BatterScore.initial(normalizedEvent.nonStriker()));

        boolean countsAsBallFaced = normalizedEvent.extraType() != ExtraType.WIDE;
        strikerScore = strikerScore.recordDelivery(normalizedEvent.batterRuns(), countsAsBallFaced);
        updatedBatters.put(normalizedEvent.batter(), strikerScore);
        updatedBatters.put(normalizedEvent.nonStriker(), nonStrikerScore);

        List<String> updatedDismissed = new ArrayList<>(innings.dismissedBatters());
        if (normalizedEvent.wicket()) {
            String outBatter = normalizedEvent.dismissedBatter();
            BatterScore outScore = updatedBatters.get(outBatter).markOut(normalizedEvent.dismissalType());
            updatedBatters.put(outBatter, outScore);
            updatedDismissed.add(outBatter);
        }
        if (normalizedEvent.nextBatter() != null) {
            updatedBatters.putIfAbsent(normalizedEvent.nextBatter(), BatterScore.initial(normalizedEvent.nextBatter()));
        }

        Map<String, BowlerFigures> updatedBowlers = new LinkedHashMap<>(innings.bowlers());
        BowlerFigures bowlerFigures = updatedBowlers.getOrDefault(
                normalizedEvent.bowler(), BowlerFigures.initial(normalizedEvent.bowler()));
        int runsChargedToBowler = switch (normalizedEvent.extraType()) {
            case BYE, LEG_BYE -> 0;
            case NO_BALL -> 1 + normalizedEvent.batterRuns();
            case NONE, WIDE -> totalRuns;
        };
        boolean bowlerWicket = normalizedEvent.wicket() && normalizedEvent.dismissalType() != DismissalType.RUN_OUT;
        int wideRunsForBowler = normalizedEvent.extraType() == ExtraType.WIDE ? normalizedEvent.extras() : 0;
        int noBallCountForBowler = normalizedEvent.extraType() == ExtraType.NO_BALL ? 1 : 0;
        bowlerFigures = bowlerFigures.recordDelivery(
                legalDelivery, runsChargedToBowler, bowlerWicket, wideRunsForBowler, noBallCountForBowler);
        updatedBowlers.put(normalizedEvent.bowler(), bowlerFigures);

        int maxLegalBalls = currentState.oversPerInnings() * BALLS_PER_OVER;
        boolean allOut = newWickets >= MAX_WICKETS;
        boolean oversCompleted = newLegalBalls >= maxLegalBalls;
        boolean targetChased = normalizedEvent.inningsNumber() == 2
                && innings.targetRuns() != null
                && newTotalRuns >= innings.targetRuns();
        boolean inningsCompleted = allOut || oversCompleted || targetChased;

        String[] nextCrease = computeNextCreaseBatters(normalizedEvent, legalDelivery, newLegalBalls, inningsCompleted);

        List<BallEvent> updatedDeliveries = new ArrayList<>(innings.deliveries());
        updatedDeliveries.add(normalizedEvent);

        InningsState updatedInnings = new InningsState(
                innings.inningsNumber(),
                innings.battingTeam(),
                innings.bowlingTeam(),
                inningsCompleted ? InningsStatus.COMPLETED : InningsStatus.IN_PROGRESS,
                newTotalRuns,
                newWickets,
                newLegalBalls,
                newWides,
                newNoBalls,
                newByes,
                newLegByes,
                innings.targetRuns(),
                nextCrease[0],
                nextCrease[1],
                normalizedEvent.bowler(),
                Map.copyOf(updatedBatters),
                Map.copyOf(updatedBowlers),
                List.copyOf(updatedDismissed),
                List.copyOf(updatedDeliveries)
        );

        return transitionMatchState(currentState, updatedInnings);
    }

    /**
     * Replays a sequence of events deterministically from an initial state.
     */
    public MatchState replay(MatchState initialState, List<BallEvent> events) {
        MatchState working = Objects.requireNonNull(initialState, "initialState must not be null");
        if (events == null || events.isEmpty()) {
            return working;
        }
        for (BallEvent event : events) {
            working = apply(working, event);
        }
        return working;
    }

    private void validateEventRules(BallEvent event, InningsState innings) {
        if (isBlank(event.batter()) || isBlank(event.nonStriker()) || isBlank(event.bowler())) {
            throw new UnsupportedCricketRuleException("Batter, non-striker, and bowler must be specified");
        }
        if (event.batter().trim().equals(event.nonStriker().trim())) {
            throw new UnsupportedCricketRuleException("Batter and non-striker cannot be the same player");
        }
        if (innings.dismissedBatters().contains(event.batter().trim())) {
            throw new InvalidMatchStateException("Striker " + event.batter().trim() + " is already dismissed");
        }
        if (innings.dismissedBatters().contains(event.nonStriker().trim())) {
            throw new InvalidMatchStateException("Non-striker " + event.nonStriker().trim() + " is already dismissed");
        }
        if (event.extraType() == null) {
            throw new UnsupportedCricketRuleException("extraType must not be null");
        }
        if (event.batterRuns() < 0 || event.batterRuns() > 6) {
            throw new UnsupportedCricketRuleException("Supported batter runs are 0 to 6; received " + event.batterRuns());
        }
        if (event.extras() < 0) {
            throw new UnsupportedCricketRuleException("Extras cannot be negative");
        }
        if (event.totalRuns() != event.batterRuns() + event.extras()) {
            throw new UnsupportedCricketRuleException(
                    "Inconsistent totalRuns: expected " + (event.batterRuns() + event.extras())
                            + " but received " + event.totalRuns());
        }
        if (event.legalDelivery() != event.extraType().isLegalDelivery()) {
            throw new UnsupportedCricketRuleException(
                    "Inconsistent legalDelivery flag for extraType " + event.extraType());
        }

        switch (event.extraType()) {
            case NONE -> {
                if (event.extras() != 0) {
                    throw new UnsupportedCricketRuleException("ExtraType.NONE cannot have extras > 0");
                }
            }
            case WIDE -> {
                if (event.extras() < 1) {
                    throw new UnsupportedCricketRuleException("Wide delivery must have at least 1 extra run");
                }
                if (event.batterRuns() != 0) {
                    throw new UnsupportedCricketRuleException("Batter runs must be 0 on a wide delivery");
                }
            }
            case NO_BALL -> {
                if (event.extras() < 1) {
                    throw new UnsupportedCricketRuleException("No-ball delivery must have at least 1 extra run");
                }
            }
            case BYE, LEG_BYE -> {
                if (event.extras() < 1) {
                    throw new UnsupportedCricketRuleException(event.extraType() + " delivery must have at least 1 extra run");
                }
                if (event.batterRuns() != 0) {
                    throw new UnsupportedCricketRuleException("Batter runs must be 0 on a " + event.extraType() + " delivery");
                }
            }
        }

        if (event.wicket()) {
            if (event.dismissalType() == null) {
                throw new UnsupportedCricketRuleException("Dismissal type is required when wicket is true");
            }
            if (isBlank(event.dismissedBatter())) {
                throw new UnsupportedCricketRuleException("Dismissed batter must be explicitly specified when wicket is true");
            }
            String dismissed = event.dismissedBatter().trim();
            String striker = event.batter().trim();
            String nonStriker = event.nonStriker().trim();
            if (!dismissed.equals(striker) && !dismissed.equals(nonStriker)) {
                throw new UnsupportedCricketRuleException(
                        "Dismissed batter '" + dismissed + "' must be either striker or non-striker");
            }
            if (event.dismissalType() != DismissalType.RUN_OUT && !dismissed.equals(striker)) {
                throw new UnsupportedCricketRuleException(
                        "Only RUN_OUT can dismiss the non-striker; received " + event.dismissalType());
            }
            if (event.extraType() == ExtraType.NO_BALL && event.dismissalType() != DismissalType.RUN_OUT) {
                throw new UnsupportedCricketRuleException(
                        "Only RUN_OUT is supported on a no-ball; received " + event.dismissalType());
            }
            if (event.extraType() == ExtraType.WIDE
                    && (event.dismissalType() == DismissalType.BOWLED
                    || event.dismissalType() == DismissalType.LBW
                    || event.dismissalType() == DismissalType.CAUGHT)) {
                throw new UnsupportedCricketRuleException(
                        event.dismissalType() + " cannot occur on a wide delivery");
            }
            if (!isBlank(event.nextBatter())) {
                String next = event.nextBatter().trim();
                String survivor = dismissed.equals(striker) ? nonStriker : striker;
                if (next.equals(dismissed) || next.equals(survivor)) {
                    throw new UnsupportedCricketRuleException(
                            "nextBatter '" + next + "' cannot be the dismissed or surviving batter");
                }
                if (innings.dismissedBatters().contains(next)) {
                    throw new InvalidMatchStateException(
                            "nextBatter '" + next + "' is already dismissed");
                }
            }
        } else if (event.dismissalType() != null || !isBlank(event.dismissedBatter()) || !isBlank(event.nextBatter())) {
            throw new UnsupportedCricketRuleException("Dismissal details must be empty when wicket is false");
        }
    }

    private String[] computeNextCreaseBatters(
            BallEvent event,
            boolean legalDelivery,
            int newLegalBalls,
            boolean inningsCompleted
    ) {
        String striker = event.batter();
        String nonStriker = event.nonStriker();

        if (event.wicket()) {
            if (event.dismissedBatter().equals(striker)) {
                striker = event.nextBatter();
            } else if (event.dismissedBatter().equals(nonStriker)) {
                nonStriker = event.nextBatter();
            }
        }

        int runningRuns = switch (event.extraType()) {
            case NONE, BYE, LEG_BYE -> event.totalRuns();
            case WIDE -> Math.max(0, event.extras() - 1);
            case NO_BALL -> event.batterRuns() > 0 ? event.batterRuns() : Math.max(0, event.extras() - 1);
        };

        if (runningRuns % 2 == 1) {
            String temp = striker;
            striker = nonStriker;
            nonStriker = temp;
        }

        boolean overCompleted = legalDelivery && (newLegalBalls % BALLS_PER_OVER == 0);
        if (overCompleted && !inningsCompleted) {
            String temp = striker;
            striker = nonStriker;
            nonStriker = temp;
        }

        return new String[]{striker, nonStriker};
    }

    private MatchState transitionMatchState(MatchState currentState, InningsState updatedInnings) {
        InningsState innings1 = currentState.innings1();
        InningsState innings2 = currentState.innings2();
        int currentInningsNumber = currentState.currentInningsNumber();
        MatchStatus matchStatus = MatchStatus.IN_PROGRESS;
        String winnerTeam = null;
        String resultSummary = null;

        if (updatedInnings.inningsNumber() == 1) {
            innings1 = updatedInnings;
            if (updatedInnings.status() == InningsStatus.COMPLETED) {
                int target = updatedInnings.totalRuns() + 1;
                innings2 = innings2.withTargetRuns(target);
                currentInningsNumber = 2;
            }
        } else {
            innings2 = updatedInnings;
            if (updatedInnings.status() == InningsStatus.COMPLETED) {
                matchStatus = MatchStatus.COMPLETED;
                int firstInningsRuns = innings1.totalRuns();
                int secondInningsRuns = innings2.totalRuns();
                Integer target = innings2.targetRuns();
                if (target != null && secondInningsRuns >= target) {
                    winnerTeam = innings2.battingTeam();
                    int wicketsRemaining = MAX_WICKETS - innings2.wickets();
                    resultSummary = winnerTeam + " won by " + wicketsRemaining
                            + (wicketsRemaining == 1 ? " wicket" : " wickets");
                } else if (secondInningsRuns == firstInningsRuns) {
                    winnerTeam = null;
                    resultSummary = "Match tied";
                } else {
                    int margin = firstInningsRuns - secondInningsRuns;
                    winnerTeam = innings1.battingTeam();
                    resultSummary = winnerTeam + " won by " + margin
                            + (margin == 1 ? " run" : " runs");
                }
            }
        }

        return new MatchState(
                currentState.matchId(),
                currentState.teamA(),
                currentState.teamB(),
                currentState.battingFirstTeam(),
                currentState.oversPerInnings(),
                matchStatus,
                currentInningsNumber,
                innings1,
                innings2,
                winnerTeam,
                resultSummary,
                currentState.appliedEventCount() + 1
        );
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
