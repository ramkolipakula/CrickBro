package com.crickbro.domain;

import java.util.Locale;

public enum DismissalType {
    BOWLED(true, true),
    CAUGHT(true, true),
    LBW(true, true),
    RUN_OUT(true, false),
    STUMPED(true, true),
    HIT_WICKET(true, true),
    RETIRED_HURT(false, false),
    RETIRED_OUT(true, false),
    OBSTRUCTING_THE_FIELD(true, false),
    HIT_THE_BALL_TWICE(true, false),
    HANDLED_THE_BALL(true, false),
    TIMED_OUT(true, false);

    private final boolean countsAsTeamWicket;
    private final boolean creditsBowler;

    DismissalType(boolean countsAsTeamWicket, boolean creditsBowler) {
        this.countsAsTeamWicket = countsAsTeamWicket;
        this.creditsBowler = creditsBowler;
    }

    public boolean countsAsTeamWicket() {
        return countsAsTeamWicket;
    }

    public boolean creditsBowler() {
        return creditsBowler;
    }

    public static DismissalType fromCricsheetKind(String kind) {
        if (kind == null || kind.isBlank()) {
            throw new UnsupportedCricketRuleException("Missing dismissal kind");
        }
        return switch (kind.trim().toLowerCase(Locale.ROOT)) {
            case "bowled" -> BOWLED;
            case "caught", "caught and bowled" -> CAUGHT;
            case "lbw" -> LBW;
            case "run out" -> RUN_OUT;
            case "stumped" -> STUMPED;
            case "hit wicket" -> HIT_WICKET;
            case "retired hurt", "retired not out" -> RETIRED_HURT;
            case "retired out" -> RETIRED_OUT;
            case "obstructing the field" -> OBSTRUCTING_THE_FIELD;
            case "hit the ball twice" -> HIT_THE_BALL_TWICE;
            case "handled the ball" -> HANDLED_THE_BALL;
            case "timed out" -> TIMED_OUT;
            default -> throw new UnsupportedCricketRuleException("Unsupported dismissal type: " + kind);
        };
    }
}
