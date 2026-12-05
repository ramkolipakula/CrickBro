package com.crickbro.domain;

/**
 * Value object representing cricket overs using integer legal-ball arithmetic.
 * Never uses decimal/floating-point arithmetic (e.g., 17 legal balls = 2.5 overs).
 */
public record Overs(int legalBalls) {

    public Overs {
        if (legalBalls < 0) {
            throw new IllegalArgumentException("legalBalls must be non-negative");
        }
    }

    public static Overs of(int legalBalls) {
        return new Overs(legalBalls);
    }

    public int completedOvers() {
        return legalBalls / 6;
    }

    public int ballsInCurrentOver() {
        return legalBalls % 6;
    }

    public String format() {
        return completedOvers() + "." + ballsInCurrentOver();
    }

    @Override
    public String toString() {
        return format();
    }
}
