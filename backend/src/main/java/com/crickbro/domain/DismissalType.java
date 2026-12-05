package com.crickbro.domain;

import java.util.Locale;

public enum DismissalType {
    BOWLED,
    CAUGHT,
    LBW,
    RUN_OUT,
    STUMPED,
    HIT_WICKET;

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
            default -> throw new UnsupportedCricketRuleException("Unsupported dismissal type: " + kind);
        };
    }
}
