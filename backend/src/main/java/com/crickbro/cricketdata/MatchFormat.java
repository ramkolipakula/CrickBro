package com.crickbro.cricketdata;

import java.util.Locale;

public enum MatchFormat {
    T20(20, 4),
    ODI(50, 10),
    TEST(null, null),
    OTHER(null, null);

    private final Integer maxOversPerInnings;
    private final Integer maxOversPerBowler;

    MatchFormat(Integer maxOversPerInnings, Integer maxOversPerBowler) {
        this.maxOversPerInnings = maxOversPerInnings;
        this.maxOversPerBowler = maxOversPerBowler;
    }

    public Integer maxOversPerInnings() {
        return maxOversPerInnings;
    }

    public Integer maxOversPerBowler() {
        return maxOversPerBowler;
    }

    public static MatchFormat fromProviderString(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.contains("T20")) {
            return T20;
        }
        if (norm.contains("ODI") || norm.contains("LIST A")) {
            return ODI;
        }
        if (norm.contains("TEST") || norm.contains("FIRST CLASS")) {
            return TEST;
        }
        return OTHER;
    }

    /**
     * Converts provider overs display (e.g. "2.5" or "17.0") into exact integer legal balls.
     */
    public static int parseOversToLegalBalls(String oversText) {
        if (oversText == null || oversText.isBlank()) {
            return 0;
        }
        String cleaned = oversText.trim();
        try {
            int dotIdx = cleaned.indexOf('.');
            if (dotIdx < 0) {
                return Math.max(0, Integer.parseInt(cleaned)) * 6;
            }
            String wholePart = cleaned.substring(0, dotIdx);
            String ballPart = cleaned.substring(dotIdx + 1);
            int completedOvers = wholePart.isEmpty() ? 0 : Math.max(0, Integer.parseInt(wholePart));
            int balls = ballPart.isEmpty() ? 0 : Math.min(5, Math.max(0, Integer.parseInt(ballPart.substring(0, 1))));
            return completedOvers * 6 + balls;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    public static String formatLegalBallsAsOvers(int legalBalls) {
        int safe = Math.max(0, legalBalls);
        return (safe / 6) + "." + (safe % 6);
    }
}
