package com.crickbro.domain;

import com.crickbro.cricketdata.MatchFormat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure domain service implementing cricket scoring rules across T20, ODI, and Test matches.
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

    public MatchState apply(BallEvent event) {
        this.state = apply(state(), event);
        return this.state;
    }

    public MatchState declareInnings(boolean enforceFollowOn) {
        this.state = declareInnings(state(), enforceFollowOn);
        return this.state;
    }

    public MatchState enforceFollowOn() {
        this.state = enforceFollowOn(state());
        return this.state;
    }

    public MatchState concludeAsDraw(String reason) {
        this.state = concludeAsDraw(state(), reason);
        return this.state;
    }

    public MatchState concludeNoResult(String reason) {
        this.state = concludeNoResult(state(), reason);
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
                rawEvent.eventTimestamp() != null ? rawEvent.eventTimestamp() : Instant.now(),
                rawEvent.effectiveWidesRuns(),
                rawEvent.effectiveNoballsRuns(),
                rawEvent.effectiveByesRuns(),
                rawEvent.effectiveLegbyesRuns(),
                rawEvent.effectivePenaltyRuns(),
                rawEvent.fielderNames(),
                rawEvent.batterPlayerId(),
                rawEvent.nonStrikerPlayerId(),
                rawEvent.bowlerPlayerId(),
                rawEvent.dismissedPlayerId()
        );

        int newTotalRuns = innings.totalRuns() + totalRuns;
        boolean countsAsWicket = normalizedEvent.wicket()
                && normalizedEvent.dismissalType() != null
                && normalizedEvent.dismissalType().countsAsTeamWicket();
        int newWickets = innings.wickets() + (countsAsWicket ? 1 : 0);
        int newLegalBalls = innings.legalBalls() + (legalDelivery ? 1 : 0);

        int newWides = innings.wides() + normalizedEvent.effectiveWidesRuns();
        int newNoBalls = innings.noBalls() + (normalizedEvent.extraType() == ExtraType.NO_BALL ? 1 : 0);
        int newByes = innings.byes() + normalizedEvent.effectiveByesRuns();
        int newLegByes = innings.legByes() + normalizedEvent.effectiveLegbyesRuns();
        int newPenalty = innings.penaltyRuns() + normalizedEvent.effectivePenaltyRuns();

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
            if (countsAsWicket) {
                BatterScore outScore = updatedBatters.get(outBatter).markOut(normalizedEvent.dismissalType());
                updatedBatters.put(outBatter, outScore);
                updatedDismissed.add(outBatter);
            }
        }
        if (normalizedEvent.nextBatter() != null) {
            updatedBatters.putIfAbsent(normalizedEvent.nextBatter(), BatterScore.initial(normalizedEvent.nextBatter()));
        }

        Map<String, BowlerFigures> updatedBowlers = new LinkedHashMap<>(innings.bowlers());
        BowlerFigures bowlerFigures = updatedBowlers.getOrDefault(
                normalizedEvent.bowler(), BowlerFigures.initial(normalizedEvent.bowler()));
        int runsChargedToBowler = switch (normalizedEvent.extraType()) {
            case BYE, LEG_BYE, PENALTY -> 0;
            case NO_BALL -> Math.max(1, normalizedEvent.effectiveNoballsRuns()) + normalizedEvent.batterRuns();
            case NONE, WIDE -> totalRuns - normalizedEvent.effectivePenaltyRuns();
        };
        boolean bowlerWicket = normalizedEvent.wicket()
                && normalizedEvent.dismissalType() != null
                && normalizedEvent.dismissalType().creditsBowler();
        int wideRunsForBowler = normalizedEvent.effectiveWidesRuns();
        int noBallCountForBowler = normalizedEvent.extraType() == ExtraType.NO_BALL ? 1 : 0;
        bowlerFigures = bowlerFigures.recordDelivery(
                legalDelivery, runsChargedToBowler, bowlerWicket, wideRunsForBowler, noBallCountForBowler);
        updatedBowlers.put(normalizedEvent.bowler(), bowlerFigures);

        boolean allOut = newWickets >= MAX_WICKETS;
        boolean oversCompleted = currentState.oversPerInnings() != null
                && newLegalBalls >= currentState.oversPerInnings() * BALLS_PER_OVER;

        boolean targetChased = false;
        if (currentState.format() != MatchFormat.TEST && normalizedEvent.inningsNumber() == 2) {
            targetChased = innings.targetRuns() != null && newTotalRuns >= innings.targetRuns();
        } else if (currentState.format() == MatchFormat.TEST && normalizedEvent.inningsNumber() == 4) {
            targetChased = innings.targetRuns() != null && newTotalRuns >= innings.targetRuns();
        }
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
                newPenalty,
                innings.declared(),
                innings.forfeited(),
                innings.followOn(),
                innings.targetRuns(),
                nextCrease[0],
                nextCrease[1],
                normalizedEvent.bowler(),
                Map.copyOf(updatedBatters),
                Map.copyOf(updatedBowlers),
                List.copyOf(updatedDismissed),
                List.copyOf(updatedDeliveries)
        );

        return transitionMatchState(currentState, updatedInnings, currentState.appliedEventCount() + 1);
    }

    public MatchState declareInnings(MatchState currentState, boolean enforceFollowOnFlag) {
        Objects.requireNonNull(currentState, "currentState must not be null");
        if (currentState.status() == MatchStatus.COMPLETED) {
            throw new InvalidMatchStateException("Cannot declare: match is already completed");
        }
        if (currentState.format() != MatchFormat.TEST) {
            throw new UnsupportedCricketRuleException("Innings declaration is only supported in Test/multi-day cricket");
        }
        InningsState current = currentState.currentInnings();
        if (current.status() == InningsStatus.COMPLETED) {
            throw new InvalidMatchStateException("Innings " + current.inningsNumber() + " is already completed");
        }
        InningsState declared = current.markDeclared();
        MatchState next = transitionMatchState(currentState, declared, currentState.appliedEventCount());
        if (enforceFollowOnFlag && next.currentInningsNumber() == 3 && next.status() != MatchStatus.COMPLETED) {
            return enforceFollowOn(next);
        }
        return next;
    }

    /**
     * Concludes the 1st innings of a limited-overs match early (e.g., rain curtailment / DLS)
     * and transitions to the 2nd innings with either an adjusted target or innings1 runs + 1.
     */
    public MatchState concludeLimitedOversInnings(MatchState currentState, Integer adjustedTargetRuns) {
        Objects.requireNonNull(currentState, "currentState must not be null");
        if (currentState.status() == MatchStatus.COMPLETED) {
            throw new InvalidMatchStateException("Cannot conclude innings: match is already completed");
        }
        if (currentState.format() == MatchFormat.TEST) {
            throw new UnsupportedCricketRuleException("Use declareInnings or concludeAsDraw for Test/multi-day matches");
        }
        InningsState current = currentState.currentInnings();
        if (current.inningsNumber() != 1) {
            throw new InvalidMatchStateException("Only limited-overs 1st innings can transition via early conclusion");
        }
        InningsState completed = current.status() == InningsStatus.COMPLETED ? current : current.markCompleted();
        MatchState next = transitionMatchState(currentState, completed, currentState.appliedEventCount());
        if (adjustedTargetRuns != null && adjustedTargetRuns > 0 && next.inningsList().size() >= 2) {
            List<InningsState> updatedList = new ArrayList<>(next.inningsList());
            updatedList.set(1, updatedList.get(1).withTargetRuns(adjustedTargetRuns));
            return new MatchState(
                    next.matchId(),
                    next.teamA(),
                    next.teamB(),
                    next.battingFirstTeam(),
                    next.format(),
                    next.oversPerInnings(),
                    next.daysScheduled(),
                    next.status(),
                    next.outcomeType(),
                    next.currentInningsNumber(),
                    next.followOnEnforced(),
                    List.copyOf(updatedList),
                    next.winnerTeam(),
                    next.resultSummary(),
                    next.appliedEventCount()
            );
        }
        return next;
    }

    public MatchState enforceFollowOn(MatchState currentState) {
        Objects.requireNonNull(currentState, "currentState must not be null");
        if (currentState.format() != MatchFormat.TEST) {
            throw new UnsupportedCricketRuleException("Follow-on only applies to Test matches");
        }
        if (currentState.status() == MatchStatus.COMPLETED) {
            throw new InvalidMatchStateException("Cannot enforce follow-on: match is already completed");
        }
        if (currentState.inningsList().size() < 4) {
            throw new InvalidMatchStateException("Follow-on requires 4-innings match state");
        }
        InningsState inn1 = currentState.innings(1);
        InningsState inn2 = currentState.innings(2);
        InningsState inn3 = currentState.innings(3);
        if (inn2.status() != InningsStatus.COMPLETED) {
            throw new InvalidMatchStateException("Cannot enforce follow-on before 2nd innings completes");
        }
        if (!inn3.deliveries().isEmpty()) {
            throw new InvalidMatchStateException("Cannot enforce follow-on after 3rd innings has begun");
        }
        int threshold = (currentState.daysScheduled() != null && currentState.daysScheduled() <= 4) ? 150 : 200;
        int lead = inn1.totalRuns() - inn2.totalRuns();
        if (lead < threshold) {
            throw new InvalidMatchStateException(
                    "Follow-on requires a first-innings lead of at least " + threshold + " runs (current lead: " + lead + ")");
        }

        List<InningsState> updatedList = new ArrayList<>(currentState.inningsList());
        updatedList.set(2, inn3.withTeamsAndFollowOn(inn2.battingTeam(), inn1.battingTeam(), true));
        updatedList.set(3, currentState.innings(4).withTeamsAndFollowOn(inn1.battingTeam(), inn2.battingTeam(), false));

        return new MatchState(
                currentState.matchId(),
                currentState.teamA(),
                currentState.teamB(),
                currentState.battingFirstTeam(),
                currentState.format(),
                currentState.oversPerInnings(),
                currentState.daysScheduled(),
                MatchStatus.IN_PROGRESS,
                MatchOutcomeType.IN_PROGRESS,
                3,
                true,
                List.copyOf(updatedList),
                null,
                null,
                currentState.appliedEventCount()
        );
    }

    public MatchState concludeAsDraw(MatchState currentState, String reason) {
        Objects.requireNonNull(currentState, "currentState must not be null");
        if (currentState.format() != MatchFormat.TEST) {
            throw new UnsupportedCricketRuleException("Only Test/multi-day matches can conclude as a Draw");
        }
        if (currentState.status() == MatchStatus.COMPLETED) {
            throw new InvalidMatchStateException("Match is already completed");
        }
        String summary = (reason != null && !reason.isBlank())
                ? "Match drawn (" + reason.trim() + ")"
                : "Match drawn";
        return new MatchState(
                currentState.matchId(),
                currentState.teamA(),
                currentState.teamB(),
                currentState.battingFirstTeam(),
                currentState.format(),
                currentState.oversPerInnings(),
                currentState.daysScheduled(),
                MatchStatus.COMPLETED,
                MatchOutcomeType.DRAW,
                currentState.currentInningsNumber(),
                currentState.followOnEnforced(),
                currentState.inningsList(),
                null,
                summary,
                currentState.appliedEventCount()
        );
    }

    public MatchState concludeNoResult(MatchState currentState, String reason) {
        Objects.requireNonNull(currentState, "currentState must not be null");
        if (currentState.status() == MatchStatus.COMPLETED) {
            throw new InvalidMatchStateException("Match is already completed");
        }
        String summary = (reason != null && !reason.isBlank())
                ? "No result (" + reason.trim() + ")"
                : "No result";
        return new MatchState(
                currentState.matchId(),
                currentState.teamA(),
                currentState.teamB(),
                currentState.battingFirstTeam(),
                currentState.format(),
                currentState.oversPerInnings(),
                currentState.daysScheduled(),
                MatchStatus.COMPLETED,
                MatchOutcomeType.NO_RESULT,
                currentState.currentInningsNumber(),
                currentState.followOnEnforced(),
                currentState.inningsList(),
                null,
                summary,
                currentState.appliedEventCount()
        );
    }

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
            case BYE, LEG_BYE, PENALTY -> {
                if (event.extras() < 1) {
                    throw new UnsupportedCricketRuleException(event.extraType() + " delivery must have at least 1 extra run");
                }
                if (event.extraType() != ExtraType.PENALTY && event.batterRuns() != 0) {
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
            boolean allowsNonStriker = event.dismissalType() == DismissalType.RUN_OUT
                    || event.dismissalType() == DismissalType.RETIRED_HURT
                    || event.dismissalType() == DismissalType.RETIRED_OUT
                    || event.dismissalType() == DismissalType.OBSTRUCTING_THE_FIELD;
            if (!allowsNonStriker && !dismissed.equals(striker)) {
                throw new UnsupportedCricketRuleException(
                        "Only RUN_OUT/RETIRED/OBSTRUCTING can dismiss the non-striker; received " + event.dismissalType());
            }
            if (event.extraType() == ExtraType.NO_BALL
                    && event.dismissalType() != DismissalType.RUN_OUT
                    && event.dismissalType() != DismissalType.OBSTRUCTING_THE_FIELD
                    && event.dismissalType() != DismissalType.HIT_THE_BALL_TWICE) {
                throw new UnsupportedCricketRuleException(
                        "Only RUN_OUT/OBSTRUCTING/HIT_TWICE is supported on a no-ball; received " + event.dismissalType());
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
            case PENALTY -> event.batterRuns();
            case WIDE -> Math.max(0, event.extras() - 1);
            case NO_BALL -> {
                int nonPenalty = event.effectiveByesRuns() + event.effectiveLegbyesRuns();
                yield event.batterRuns() > 0 ? event.batterRuns() : nonPenalty;
            }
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

    private MatchState transitionMatchState(MatchState currentState, InningsState updatedInnings, int appliedCount) {
        List<InningsState> list = new ArrayList<>(currentState.inningsList());
        list.set(updatedInnings.inningsNumber() - 1, updatedInnings);

        if (currentState.format() != MatchFormat.TEST) {
            return transitionLimitedOvers(currentState, updatedInnings, list, appliedCount);
        }
        return transitionTestMatch(currentState, updatedInnings, list, appliedCount);
    }

    private MatchState transitionLimitedOvers(
            MatchState currentState,
            InningsState updatedInnings,
            List<InningsState> list,
            int appliedCount
    ) {
        int currentInningsNumber = currentState.currentInningsNumber();
        MatchStatus matchStatus = MatchStatus.IN_PROGRESS;
        MatchOutcomeType outcomeType = MatchOutcomeType.IN_PROGRESS;
        String winnerTeam = null;
        String resultSummary = null;

        if (updatedInnings.inningsNumber() == 1) {
            if (updatedInnings.status() == InningsStatus.COMPLETED) {
                int target = updatedInnings.totalRuns() + 1;
                list.set(1, list.get(1).withTargetRuns(target));
                currentInningsNumber = 2;
            }
        } else {
            if (updatedInnings.status() == InningsStatus.COMPLETED) {
                matchStatus = MatchStatus.COMPLETED;
                int firstInningsRuns = list.get(0).totalRuns();
                int secondInningsRuns = list.get(1).totalRuns();
                Integer target = list.get(1).targetRuns();
                if (target != null && secondInningsRuns >= target) {
                    outcomeType = MatchOutcomeType.WIN;
                    winnerTeam = list.get(1).battingTeam();
                    int wicketsRemaining = MAX_WICKETS - list.get(1).wickets();
                    resultSummary = winnerTeam + " won by " + wicketsRemaining
                            + (wicketsRemaining == 1 ? " wicket" : " wickets");
                } else if (secondInningsRuns == firstInningsRuns) {
                    outcomeType = MatchOutcomeType.TIE;
                    winnerTeam = null;
                    resultSummary = "Match tied";
                } else {
                    outcomeType = MatchOutcomeType.WIN;
                    int margin = firstInningsRuns - secondInningsRuns;
                    winnerTeam = list.get(0).battingTeam();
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
                currentState.format(),
                currentState.oversPerInnings(),
                currentState.daysScheduled(),
                matchStatus,
                outcomeType,
                currentInningsNumber,
                currentState.followOnEnforced(),
                List.copyOf(list),
                winnerTeam,
                resultSummary,
                appliedCount
        );
    }

    private MatchState transitionTestMatch(
            MatchState currentState,
            InningsState updatedInnings,
            List<InningsState> list,
            int appliedCount
    ) {
        int currentInningsNumber = currentState.currentInningsNumber();
        MatchStatus matchStatus = MatchStatus.IN_PROGRESS;
        MatchOutcomeType outcomeType = MatchOutcomeType.IN_PROGRESS;
        String winnerTeam = null;
        String resultSummary = null;

        int innNum = updatedInnings.inningsNumber();
        if (updatedInnings.status() == InningsStatus.COMPLETED) {
            if (innNum == 1) {
                currentInningsNumber = 2;
            } else if (innNum == 2) {
                currentInningsNumber = 3;
            } else if (innNum == 3) {
                InningsState inn1 = list.get(0);
                InningsState inn2 = list.get(1);
                InningsState inn3 = list.get(2);
                String team3 = inn3.battingTeam();
                String otherTeam = inn3.bowlingTeam();

                int team3Total = sumTeamRuns(list.subList(0, 3), team3);
                int otherTotal = sumTeamRuns(list.subList(0, 3), otherTeam);

                if (inn3.followOn()) {
                    // Following-on team (Team B) just completed 2nd turn; if still behind Team A's 1st innings -> innings victory!
                    if (team3Total < otherTotal) {
                        int margin = otherTotal - team3Total;
                        matchStatus = MatchStatus.COMPLETED;
                        outcomeType = MatchOutcomeType.WIN;
                        winnerTeam = otherTeam;
                        resultSummary = winnerTeam + " won by an innings and " + margin + (margin == 1 ? " run" : " runs");
                    } else {
                        int target = (team3Total - otherTotal) + 1;
                        list.set(3, list.get(3).withTeamsAndFollowOn(otherTeam, team3, false).withTargetRuns(target));
                        currentInningsNumber = 4;
                    }
                } else {
                    // Normal order: Team A batted 1 & 3, Team B batted 2
                    if (team3Total < otherTotal) {
                        int margin = otherTotal - team3Total;
                        matchStatus = MatchStatus.COMPLETED;
                        outcomeType = MatchOutcomeType.WIN;
                        winnerTeam = otherTeam;
                        resultSummary = winnerTeam + " won by an innings and " + margin + (margin == 1 ? " run" : " runs");
                    } else {
                        int target = (team3Total - otherTotal) + 1;
                        list.set(3, list.get(3).withTeamsAndFollowOn(otherTeam, team3, false).withTargetRuns(target));
                        currentInningsNumber = 4;
                    }
                }
            } else if (innNum == 4) {
                InningsState inn4 = list.get(3);
                String chasingTeam = inn4.battingTeam();
                String defendingTeam = inn4.bowlingTeam();
                int chasingTotal = sumTeamRuns(list, chasingTeam);
                int defendingTotal = sumTeamRuns(list, defendingTeam);

                matchStatus = MatchStatus.COMPLETED;
                if (chasingTotal > defendingTotal) {
                    outcomeType = MatchOutcomeType.WIN;
                    winnerTeam = chasingTeam;
                    int wicketsLeft = MAX_WICKETS - inn4.wickets();
                    resultSummary = winnerTeam + " won by " + wicketsLeft + (wicketsLeft == 1 ? " wicket" : " wickets");
                } else if (chasingTotal == defendingTotal) {
                    outcomeType = MatchOutcomeType.TIE;
                    winnerTeam = null;
                    resultSummary = "Match tied";
                } else {
                    outcomeType = MatchOutcomeType.WIN;
                    int margin = defendingTotal - chasingTotal;
                    winnerTeam = defendingTeam;
                    resultSummary = winnerTeam + " won by " + margin + (margin == 1 ? " run" : " runs");
                }
            }
        }

        return new MatchState(
                currentState.matchId(),
                currentState.teamA(),
                currentState.teamB(),
                currentState.battingFirstTeam(),
                currentState.format(),
                currentState.oversPerInnings(),
                currentState.daysScheduled(),
                matchStatus,
                outcomeType,
                currentInningsNumber,
                currentState.followOnEnforced(),
                List.copyOf(list),
                winnerTeam,
                resultSummary,
                appliedCount
        );
    }

    private static int sumTeamRuns(List<InningsState> innings, String teamName) {
        int sum = 0;
        for (InningsState inn : innings) {
            if (inn.battingTeam().equals(teamName)) {
                sum += inn.totalRuns();
            }
        }
        return sum;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
