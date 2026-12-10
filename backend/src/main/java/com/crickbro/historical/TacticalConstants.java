package com.crickbro.historical;

/**
 * Single source of truth for canonical match phases and tactical decision categories
 * persisted in historical_tactical_events and queried by analytical predictors.
 */
public final class TacticalConstants {

    private TacticalConstants() {
    }

    public enum MatchPhase {
        NEW_BALL,
        SECOND_NEW_BALL,
        MIDDLE_OVERS,
        TEST_FOURTH_INNINGS,
        POWERPLAY,
        MIDDLE,
        DEATH
    }

    public enum DecisionCategory {
        DEATH_BOWLER_DEPLOYED,
        PART_TIME_OR_DEPTH_BOWLER,
        WICKET_PRESERVATION_CONSOLIDATION,
        BATTING_ACCELERATION,
        BOWLER_ROTATION_CHANGE,
        SPELL_CONTINUATION
    }
}
