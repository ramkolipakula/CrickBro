package com.crickbro.domain;

import com.crickbro.cricketdata.MatchFormat;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestMatchEngineTest {

    private static final UUID MATCH_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private BallEvent ball(
            int innings,
            int seq,
            String batter,
            String nonStriker,
            String bowler,
            int batterRuns,
            int extras,
            ExtraType extraType,
            boolean wicket,
            DismissalType dismissalType,
            String dismissedBatter,
            String nextBatter
    ) {
        return new BallEvent(
                UUID.randomUUID(),
                "test-key-" + innings + "-" + seq,
                MATCH_ID,
                innings,
                seq,
                0,
                1,
                batter,
                nonStriker,
                bowler,
                batterRuns,
                extras,
                extraType,
                batterRuns + extras,
                extraType.isLegalDelivery(),
                wicket,
                dismissalType,
                dismissedBatter,
                nextBatter,
                Instant.parse("2026-01-01T10:00:00Z")
        );
    }

    @Test
    void testMatchSupportsDeclarationFollowOnAndInningsVictory() {
        MatchEngine engine = new MatchEngine(
                MatchState.initialTest(MATCH_ID, "India", "Australia", "India", 5));

        assertThat(engine.state().format()).isEqualTo(MatchFormat.TEST);
        assertThat(engine.state().oversPerInnings()).isNull();

        // Innings 1: India scores 300/2 (simulated via 50 sixes) and declares
        int seq1 = 1;
        for (int i = 0; i < 50; i++) {
            engine.apply(ball(1, seq1++, "Jaiswal", "Gill", "Starc", 6, 0, ExtraType.NONE, false, null, null, null));
        }
        MatchState declared1 = engine.declareInnings(false);
        assertThat(declared1.innings1().declared()).isTrue();
        assertThat(declared1.innings1().status()).isEqualTo(InningsStatus.COMPLETED);
        assertThat(declared1.innings1().totalRuns()).isEqualTo(300);
        assertThat(declared1.currentInningsNumber()).isEqualTo(2);
        assertThat(declared1.status()).isEqualTo(MatchStatus.IN_PROGRESS);

        // Innings 2: Australia all out for 80 (trail by 220 >= 200 -> follow-on available)
        int seq2 = 1;
        for (int i = 0; i < 13; i++) {
            engine.apply(ball(2, seq2++, "Aus1", "Aus2", "Bumrah", 6, 0, ExtraType.NONE, false, null, null, null));
        }
        engine.apply(ball(2, seq2++, "Aus1", "Aus2", "Bumrah", 2, 0, ExtraType.NONE, false, null, null, null));
        for (int w = 1; w <= 10; w++) {
            InningsState inn2 = engine.state().innings(2);
            String striker = inn2.striker() != null ? inn2.striker() : "Aus1";
            String nonStriker = inn2.nonStriker() != null ? inn2.nonStriker() : "Aus2";
            String nextName = w < 10 ? "Aus" + (w + 2) : null;
            engine.apply(ball(2, seq2++, striker, nonStriker, "Bumrah", 0, 0, ExtraType.NONE,
                    true, DismissalType.BOWLED, striker, nextName));
        }
        // Enforce follow-on after innings 2 completes with 220 run lead
        MatchState afterFollowOn = engine.enforceFollowOn();
        assertThat(afterFollowOn.followOnEnforced()).isTrue();
        assertThat(afterFollowOn.currentInningsNumber()).isEqualTo(3);
        assertThat(afterFollowOn.innings(3).battingTeam()).isEqualTo("Australia");
        assertThat(afterFollowOn.innings(3).followOn()).isTrue();

        // Innings 3: Australia all out for 150 (total 80 + 150 = 230 < 300) -> India wins by an innings and 70 runs
        int seq3 = 1;
        for (int i = 0; i < 25; i++) {
            engine.apply(ball(3, seq3++, "AusA", "AusB", "Ashwin", 6, 0, ExtraType.NONE, false, null, null, null));
        }
        for (int w = 1; w <= 10; w++) {
            InningsState inn3 = engine.state().innings(3);
            String striker = inn3.striker() != null ? inn3.striker() : "AusA";
            String nonStriker = inn3.nonStriker() != null ? inn3.nonStriker() : "AusB";
            String nextName = w < 10 ? "AusF" + (w + 2) : null;
            engine.apply(ball(3, seq3++, striker, nonStriker, "Ashwin", 0, 0, ExtraType.NONE,
                    true, DismissalType.LBW, striker, nextName));
        }

        MatchState finalState = engine.state();
        assertThat(finalState.status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(finalState.outcomeType()).isEqualTo(MatchOutcomeType.WIN);
        assertThat(finalState.winnerTeam()).isEqualTo("India");
        assertThat(finalState.resultSummary()).isEqualTo("India won by an innings and 70 runs");
    }

    @Test
    void testMatchSupportsFourthInningsChaseAndDraw() {
        MatchEngine chaseEngine = new MatchEngine(
                MatchState.initialTest(MATCH_ID, "England", "New Zealand", "England", 5));

        // Inn 1: Eng 100 dec
        for (int i = 1; i <= 17; i++) {
            chaseEngine.apply(ball(1, i, "Crawley", "Duckett", "Southee", i == 17 ? 4 : 6, 0, ExtraType.NONE, false, null, null, null));
        }
        chaseEngine.declareInnings(false);

        // Inn 2: NZ 100 dec
        for (int i = 1; i <= 17; i++) {
            chaseEngine.apply(ball(2, i, "Conway", "Latham", "Anderson", i == 17 ? 4 : 6, 0, ExtraType.NONE, false, null, null, null));
        }
        chaseEngine.declareInnings(false);
        assertThat(chaseEngine.state().currentInningsNumber()).isEqualTo(3);
        assertThat(chaseEngine.state().innings(3).battingTeam()).isEqualTo("England");

        // Inn 3: Eng 20 dec -> target for NZ in 4th innings = (120 - 100) + 1 = 21
        chaseEngine.apply(ball(3, 1, "Crawley", "Duckett", "Boult", 6, 0, ExtraType.NONE, false, null, null, null));
        chaseEngine.apply(ball(3, 2, "Crawley", "Duckett", "Boult", 6, 0, ExtraType.NONE, false, null, null, null));
        chaseEngine.apply(ball(3, 3, "Crawley", "Duckett", "Boult", 6, 0, ExtraType.NONE, false, null, null, null));
        chaseEngine.apply(ball(3, 4, "Crawley", "Duckett", "Boult", 2, 0, ExtraType.NONE, false, null, null, null));
        MatchState afterInn3 = chaseEngine.declareInnings(false);

        assertThat(afterInn3.currentInningsNumber()).isEqualTo(4);
        assertThat(afterInn3.innings(4).battingTeam()).isEqualTo("New Zealand");
        assertThat(afterInn3.innings(4).targetRuns()).isEqualTo(21);
        assertThat(afterInn3.target()).isEqualTo(21);

        // Inn 4: NZ chases 21 in 4 balls
        chaseEngine.apply(ball(4, 1, "Conway", "Latham", "Wood", 6, 0, ExtraType.NONE, false, null, null, null));
        chaseEngine.apply(ball(4, 2, "Conway", "Latham", "Wood", 6, 0, ExtraType.NONE, false, null, null, null));
        chaseEngine.apply(ball(4, 3, "Conway", "Latham", "Wood", 6, 0, ExtraType.NONE, false, null, null, null));
        MatchState won = chaseEngine.apply(ball(4, 4, "Conway", "Latham", "Wood", 4, 0, ExtraType.NONE, false, null, null, null));

        assertThat(won.status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(won.winnerTeam()).isEqualTo("New Zealand");
        assertThat(won.resultSummary()).isEqualTo("New Zealand won by 10 wickets");

        // Draw test
        MatchEngine drawEngine = new MatchEngine(
                MatchState.initialTest(MATCH_ID, "England", "Australia", "England", 5));
        drawEngine.apply(ball(1, 1, "A", "B", "C", 4, 0, ExtraType.NONE, false, null, null, null));
        MatchState drawn = drawEngine.concludeAsDraw("Day 5 time expired");
        assertThat(drawn.status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(drawn.outcomeType()).isEqualTo(MatchOutcomeType.DRAW);
        assertThat(drawn.winnerTeam()).isNull();
        assertThat(drawn.resultSummary()).contains("Match drawn");
    }

    @Test
    void retiredHurtDoesNotIncrementTeamWicketsWhileRetiredOutDoes() {
        MatchEngine engine = new MatchEngine(
                MatchState.initialTest(MATCH_ID, "India", "England", "India", 5));

        MatchState s1 = engine.apply(ball(1, 1, "Gill", "Jaiswal", "Anderson", 0, 0, ExtraType.NONE,
                true, DismissalType.RETIRED_HURT, "Gill", "Kohli"));
        assertThat(s1.innings1().wickets()).isEqualTo(0);
        assertThat(s1.innings1().striker()).isEqualTo("Kohli");
        assertThat(s1.innings1().batters().get("Gill").out()).isFalse();

        MatchState s2 = engine.apply(ball(1, 2, "Kohli", "Jaiswal", "Anderson", 0, 0, ExtraType.NONE,
                true, DismissalType.RETIRED_OUT, "Kohli", "Pant"));
        assertThat(s2.innings1().wickets()).isEqualTo(1);
        assertThat(s2.innings1().batters().get("Kohli").out()).isTrue();
        assertThat(s2.innings1().bowlers().get("Anderson").wickets()).isEqualTo(0);
    }

    @Test
    void cannotEnforceFollowOnWithoutRequiredLead() {
        MatchEngine engine = new MatchEngine(
                MatchState.initialTest(MATCH_ID, "India", "Australia", "India", 5));
        engine.apply(ball(1, 1, "A", "B", "C", 6, 0, ExtraType.NONE, false, null, null, null));
        engine.declareInnings(false);
        engine.apply(ball(2, 1, "D", "E", "F", 4, 0, ExtraType.NONE, false, null, null, null));
        engine.declareInnings(false); // lead is only 2 (< 200)
        assertThatThrownBy(engine::enforceFollowOn).isInstanceOf(InvalidMatchStateException.class);
    }
}
