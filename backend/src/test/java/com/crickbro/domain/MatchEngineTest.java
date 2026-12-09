package com.crickbro.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MatchEngineTest {

    private static final UUID MATCH_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private MatchEngine newT20Engine() {
        return new MatchEngine(MatchState.initial(MATCH_ID, "India", "Australia", "India", 20));
    }

    private BallEvent event(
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
                "key-" + innings + "-" + seq,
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
                Instant.parse("2026-01-01T14:00:00Z")
        );
    }

    @Test
    void oversFormattingUsesIntegerLegalBalls() {
        assertThat(Overs.of(0).format()).isEqualTo("0.0");
        assertThat(Overs.of(17).format()).isEqualTo("2.5");
        assertThat(Overs.of(120).format()).isEqualTo("20.0");
    }

    @Test
    void normalDeliveryBoundaryAndSixUpdateScoreAndStats() {
        MatchEngine engine = newT20Engine();

        engine.apply(event(1, 1, "Rohit", "Gill", "Starc", 0, 0, ExtraType.NONE, false, null, null, null));
        engine.apply(event(1, 2, "Rohit", "Gill", "Starc", 4, 0, ExtraType.NONE, false, null, null, null));
        MatchState state = engine.apply(event(1, 3, "Rohit", "Gill", "Starc", 6, 0, ExtraType.NONE, false, null, null, null));

        InningsState inn = state.innings1();
        assertThat(inn.totalRuns()).isEqualTo(10);
        assertThat(inn.legalBalls()).isEqualTo(3);
        assertThat(inn.oversFormatted()).isEqualTo("0.3");
        assertThat(inn.striker()).isEqualTo("Rohit");
        assertThat(inn.batters().get("Rohit").runs()).isEqualTo(10);
        assertThat(inn.batters().get("Rohit").ballsFaced()).isEqualTo(3);
        assertThat(inn.batters().get("Rohit").fours()).isEqualTo(1);
        assertThat(inn.batters().get("Rohit").sixes()).isEqualTo(1);
    }

    @Test
    void wideAndNoBallDoNotCountAsLegalDeliveries() {
        MatchEngine engine = newT20Engine();

        // Wide + 0 additional runs -> 1 extra, 0 legal balls, strike stays Rohit
        MatchState afterWide = engine.apply(
                event(1, 1, "Rohit", "Gill", "Starc", 0, 1, ExtraType.WIDE, false, null, null, null));
        assertThat(afterWide.innings1().totalRuns()).isEqualTo(1);
        assertThat(afterWide.innings1().legalBalls()).isEqualTo(0);
        assertThat(afterWide.innings1().wides()).isEqualTo(1);
        assertThat(afterWide.innings1().striker()).isEqualTo("Rohit");
        assertThat(afterWide.innings1().batters().get("Rohit").ballsFaced()).isEqualTo(0);

        // No-ball + 4 batter runs -> 5 total runs, 0 legal balls, Rohit gets 4 runs & 1 ball faced
        MatchState afterNoBall = engine.apply(
                event(1, 2, "Rohit", "Gill", "Starc", 4, 1, ExtraType.NO_BALL, false, null, null, null));
        assertThat(afterNoBall.innings1().totalRuns()).isEqualTo(6);
        assertThat(afterNoBall.innings1().legalBalls()).isEqualTo(0);
        assertThat(afterNoBall.innings1().noBalls()).isEqualTo(1);
        assertThat(afterNoBall.innings1().batters().get("Rohit").runs()).isEqualTo(4);
        assertThat(afterNoBall.innings1().batters().get("Rohit").ballsFaced()).isEqualTo(1);

        // Wide + 1 extra run (2 total wides) -> rotates strike to Gill
        MatchState afterWideRun = engine.apply(
                event(1, 3, "Rohit", "Gill", "Starc", 0, 2, ExtraType.WIDE, false, null, null, null));
        assertThat(afterWideRun.innings1().totalRuns()).isEqualTo(8);
        assertThat(afterWideRun.innings1().legalBalls()).isEqualTo(0);
        assertThat(afterWideRun.innings1().striker()).isEqualTo("Gill");
    }

    @Test
    void byeAndLegByeCountAsLegalDeliveriesWithoutChargingBowler() {
        MatchEngine engine = newT20Engine();

        engine.apply(event(1, 1, "Rohit", "Gill", "Cummins", 0, 1, ExtraType.BYE, false, null, null, null));
        MatchState state = engine.apply(
                event(1, 2, "Gill", "Rohit", "Cummins", 0, 2, ExtraType.LEG_BYE, false, null, null, null));

        InningsState inn = state.innings1();
        assertThat(inn.totalRuns()).isEqualTo(3);
        assertThat(inn.legalBalls()).isEqualTo(2);
        assertThat(inn.byes()).isEqualTo(1);
        assertThat(inn.legByes()).isEqualTo(2);
        assertThat(inn.striker()).isEqualTo("Gill");
        assertThat(inn.bowlers().get("Cummins").runsConceded()).isEqualTo(0);
        assertThat(inn.bowlers().get("Cummins").legalBalls()).isEqualTo(2);
    }

    @Test
    void strikeRotationAndEndOfOverStrikeChange() {
        MatchEngine engine = newT20Engine();

        // Ball 1: 1 run -> swap to Gill
        MatchState s1 = engine.apply(event(1, 1, "Rohit", "Gill", "Starc", 1, 0, ExtraType.NONE, false, null, null, null));
        assertThat(s1.innings1().striker()).isEqualTo("Gill");

        // Ball 2..5: dots -> Gill stays on strike
        engine.apply(event(1, 2, "Gill", "Rohit", "Starc", 0, 0, ExtraType.NONE, false, null, null, null));
        engine.apply(event(1, 3, "Gill", "Rohit", "Starc", 0, 0, ExtraType.NONE, false, null, null, null));
        engine.apply(event(1, 4, "Gill", "Rohit", "Starc", 2, 0, ExtraType.NONE, false, null, null, null));
        engine.apply(event(1, 5, "Gill", "Rohit", "Starc", 0, 0, ExtraType.NONE, false, null, null, null));

        // Ball 6: 0 runs -> end of over swaps strike back to Rohit
        MatchState s6 = engine.apply(event(1, 6, "Gill", "Rohit", "Starc", 0, 0, ExtraType.NONE, false, null, null, null));
        assertThat(s6.innings1().oversFormatted()).isEqualTo("1.0");
        assertThat(s6.innings1().striker()).isEqualTo("Rohit");

        // Over 2: 5 dots then 1 run on 6th ball -> 1 run swaps, end of over swaps back -> Rohit retains strike!
        for (int b = 7; b <= 11; b++) {
            engine.apply(event(1, b, "Rohit", "Gill", "Hazlewood", 0, 0, ExtraType.NONE, false, null, null, null));
        }
        MatchState s12 = engine.apply(event(1, 12, "Rohit", "Gill", "Hazlewood", 1, 0, ExtraType.NONE, false, null, null, null));
        assertThat(s12.innings1().oversFormatted()).isEqualTo("2.0");
        assertThat(s12.innings1().striker()).isEqualTo("Rohit");
    }

    @Test
    void wicketAndRunOutOfNonStrikerTrackedExplicitly() {
        MatchEngine engine = newT20Engine();

        // Bowled striker
        MatchState s1 = engine.apply(event(1, 1, "Rohit", "Gill", "Starc", 0, 0, ExtraType.NONE,
                true, DismissalType.BOWLED, "Rohit", "Kohli"));
        assertThat(s1.innings1().wickets()).isEqualTo(1);
        assertThat(s1.innings1().dismissedBatters()).containsExactly("Rohit");
        assertThat(s1.innings1().batters().get("Rohit").out()).isTrue();
        assertThat(s1.innings1().batters().get("Rohit").dismissalType()).isEqualTo(DismissalType.BOWLED);
        assertThat(s1.innings1().striker()).isEqualTo("Kohli");
        assertThat(s1.innings1().bowlers().get("Starc").wickets()).isEqualTo(1);

        // Run out of NON-STRIKER (Gill), while Kohli is striker! Bowler should NOT get a wicket.
        MatchState s2 = engine.apply(event(1, 2, "Kohli", "Gill", "Starc", 0, 0, ExtraType.NONE,
                true, DismissalType.RUN_OUT, "Gill", "Surya"));
        assertThat(s2.innings1().wickets()).isEqualTo(2);
        assertThat(s2.innings1().dismissedBatters()).containsExactly("Rohit", "Gill");
        assertThat(s2.innings1().batters().get("Gill").out()).isTrue();
        assertThat(s2.innings1().batters().get("Gill").dismissalType()).isEqualTo(DismissalType.RUN_OUT);
        assertThat(s2.innings1().batters().get("Kohli").out()).isFalse();
        assertThat(s2.innings1().striker()).isEqualTo("Kohli");
        assertThat(s2.innings1().nonStriker()).isEqualTo("Surya");
        assertThat(s2.innings1().bowlers().get("Starc").wickets()).isEqualTo(1);
    }

    @Test
    void inningsCompletionTargetCalculationAndMatchCompletionByWicketsAndRuns() {
        // 2-over match for concise full simulation
        MatchEngine engine = new MatchEngine(MatchState.initial(MATCH_ID, "India", "Australia", "India", 2));

        // Innings 1: 12 legal balls scoring 18 runs
        int seq = 1;
        for (int i = 0; i < 12; i++) {
            int runs = (i % 2 == 0) ? 2 : 1;
            String striker = (i % 2 == 0) ? "Rohit" : "Gill";
            String nonStriker = striker.equals("Rohit") ? "Gill" : "Rohit";
            engine.apply(event(1, seq++, striker, nonStriker, "Starc", runs, 0, ExtraType.NONE, false, null, null, null));
        }
        MatchState afterInn1 = engine.state();
        assertThat(afterInn1.innings1().status()).isEqualTo(InningsStatus.COMPLETED);
        assertThat(afterInn1.innings1().totalRuns()).isEqualTo(18);
        assertThat(afterInn1.innings1().oversFormatted()).isEqualTo("2.0");
        assertThat(afterInn1.currentInningsNumber()).isEqualTo(2);
        assertThat(afterInn1.target()).isEqualTo(19);
        assertThat(afterInn1.status()).isEqualTo(MatchStatus.IN_PROGRESS);

        // Innings 2: Australia chases 19 in 4 balls (6, 6, 6, 1)
        engine.apply(event(2, 1, "Warner", "Head", "Bumrah", 6, 0, ExtraType.NONE, false, null, null, null));
        engine.apply(event(2, 2, "Warner", "Head", "Bumrah", 6, 0, ExtraType.NONE, false, null, null, null));
        engine.apply(event(2, 3, "Warner", "Head", "Bumrah", 6, 0, ExtraType.NONE, false, null, null, null));
        MatchState completed = engine.apply(event(2, 4, "Warner", "Head", "Bumrah", 1, 0, ExtraType.NONE, false, null, null, null));

        assertThat(completed.innings2().status()).isEqualTo(InningsStatus.COMPLETED);
        assertThat(completed.status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(completed.winnerTeam()).isEqualTo("Australia");
        assertThat(completed.resultSummary()).isEqualTo("Australia won by 10 wickets");
    }

    @Test
    void inningsCompletesAtTenWicketsAndDefendingTeamWinsByRuns() {
        MatchEngine engine = new MatchEngine(MatchState.initial(MATCH_ID, "India", "Australia", "India", 20));

        // First ball: 6 runs
        engine.apply(event(1, 1, "Batter1", "Batter2", "Starc", 6, 0, ExtraType.NONE, false, null, null, null));
        // Next 10 balls: wickets
        for (int w = 1; w <= 10; w++) {
            String striker = "Batter" + w;
            String nonStriker = "Batter11";
            if (w == 10) {
                striker = "Batter10";
            }
            engine.apply(event(1, w + 1, striker, nonStriker, "Starc", 0, 0, ExtraType.NONE,
                    true, DismissalType.BOWLED, striker, w < 10 ? "Batter" + (w + 1) : null));
        }

        MatchState afterInn1 = engine.state();
        assertThat(afterInn1.innings1().status()).isEqualTo(InningsStatus.COMPLETED);
        assertThat(afterInn1.innings1().wickets()).isEqualTo(10);
        assertThat(afterInn1.target()).isEqualTo(7);

        // Innings 2: Australia all out for 4
        for (int w = 1; w <= 10; w++) {
            String striker = "Aus" + w;
            String nonStriker = "Aus11";
            if (w == 1) {
                engine.apply(event(2, 1, striker, nonStriker, "Bumrah", 4, 0, ExtraType.NONE, false, null, null, null));
            }
            engine.apply(event(2, w + 1, striker, nonStriker, "Bumrah", 0, 0, ExtraType.NONE,
                    true, DismissalType.LBW, striker, w < 10 ? "Aus" + (w + 1) : null));
        }

        MatchState completed = engine.state();
        assertThat(completed.status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(completed.winnerTeam()).isEqualTo("India");
        assertThat(completed.resultSummary()).isEqualTo("India won by 2 runs");
    }

    @Test
    void unsupportedRulesAreRejectedExplicitly() {
        MatchEngine engine = newT20Engine();

        assertThatThrownBy(() -> engine.apply(
                event(1, 1, "Rohit", "Gill", "Starc", 7, 0, ExtraType.NONE, false, null, null, null)))
                .isInstanceOf(UnsupportedCricketRuleException.class);

        assertThatThrownBy(() -> engine.apply(
                event(1, 1, "Rohit", "Gill", "Starc", 0, 0, ExtraType.NONE,
                        true, DismissalType.BOWLED, "Gill", "Kohli")))
                .isInstanceOf(UnsupportedCricketRuleException.class);

        assertThatThrownBy(() -> engine.apply(
                event(1, 1, "Rohit", "Gill", "Starc", 0, 1, ExtraType.NO_BALL,
                        true, DismissalType.CAUGHT, "Rohit", "Kohli")))
                .isInstanceOf(UnsupportedCricketRuleException.class);

        assertThatThrownBy(() -> DismissalType.fromCricsheetKind("unknown dismissal kind"))
                .isInstanceOf(UnsupportedCricketRuleException.class);
    }
}
