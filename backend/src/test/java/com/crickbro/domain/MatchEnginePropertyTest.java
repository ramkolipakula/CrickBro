package com.crickbro.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MatchEnginePropertyTest {

    @Test
    void randomizedT20MatchesPreserveAllScoringAndReplayInvariants() {
        MatchEngine engine = new MatchEngine();
        Random random = new Random(20261203L);

        for (int sim = 0; sim < 50; sim++) {
            UUID matchId = UUID.randomUUID();
            int oversPerInnings = 20;
            MatchState state = MatchState.initial(matchId, "TeamAlpha", "TeamBeta", "TeamAlpha", oversPerInnings);
            List<BallEvent> recordedEvents = new ArrayList<>();

            int prevInnings = 1;
            int prevRuns = 0;

            while (state.status() != MatchStatus.COMPLETED) {
                InningsState inn = state.currentInnings();
                if (inn.inningsNumber() != prevInnings) {
                    prevInnings = inn.inningsNumber();
                    prevRuns = 0;
                }

                int seq = inn.deliveries().size() + 1;
                String striker = inn.striker() != null ? inn.striker() : "P" + inn.inningsNumber() + "_1";
                String nonStriker = inn.nonStriker() != null ? inn.nonStriker() : "P" + inn.inningsNumber() + "_2";
                String bowler = "B" + ((inn.legalBalls() / 6) % 5 + 1);

                ExtraType extraType = switch (random.nextInt(12)) {
                    case 0 -> ExtraType.WIDE;
                    case 1 -> ExtraType.NO_BALL;
                    case 2 -> ExtraType.BYE;
                    case 3 -> ExtraType.LEG_BYE;
                    default -> ExtraType.NONE;
                };

                int batterRuns = (extraType == ExtraType.NONE || extraType == ExtraType.NO_BALL)
                        ? new int[]{0, 0, 1, 1, 2, 3, 4, 6}[random.nextInt(8)]
                        : 0;
                int extras = switch (extraType) {
                    case NONE -> 0;
                    case WIDE -> 1 + (random.nextInt(5) == 0 ? 1 : 0);
                    case NO_BALL -> 1;
                    case BYE, LEG_BYE -> 1 + random.nextInt(2);
                    case PENALTY -> 5;
                };

                boolean wicket = false;
                DismissalType dismissalType = null;
                String dismissedBatter = null;
                String nextBatter = null;

                if (inn.wickets() < 10 && random.nextInt(14) == 0) {
                    if (extraType == ExtraType.NONE || extraType == ExtraType.BYE || extraType == ExtraType.LEG_BYE) {
                        wicket = true;
                        DismissalType[] types = extraType == ExtraType.NONE
                                ? java.util.Arrays.stream(DismissalType.values())
                                        .filter(DismissalType::countsAsTeamWicket)
                                        .toArray(DismissalType[]::new)
                                : new DismissalType[]{DismissalType.RUN_OUT};
                        dismissalType = types[random.nextInt(types.length)];
                        dismissedBatter = (dismissalType == DismissalType.RUN_OUT && random.nextBoolean())
                                ? nonStriker
                                : striker;
                        if (inn.wickets() + 1 < 10) {
                            nextBatter = "P" + inn.inningsNumber() + "_" + (inn.wickets() + 3);
                        }
                    }
                }

                BallEvent event = new BallEvent(
                        UUID.randomUUID(),
                        "prop-" + sim + "-" + inn.inningsNumber() + "-" + seq,
                        matchId,
                        inn.inningsNumber(),
                        seq,
                        inn.legalBalls() / 6,
                        (inn.legalBalls() % 6) + 1,
                        striker,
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
                        Instant.EPOCH.plusSeconds(recordedEvents.size() * 15L)
                );

                state = engine.apply(state, event);
                recordedEvents.add(event);

                InningsState updatedInn = event.inningsNumber() == 1 ? state.innings1() : state.innings2();
                assertThat(updatedInn.totalRuns()).isGreaterThanOrEqualTo(prevRuns);
                assertThat(updatedInn.wickets()).isBetween(0, MatchEngine.MAX_WICKETS);
                assertThat(updatedInn.legalBalls()).isBetween(0, oversPerInnings * MatchEngine.BALLS_PER_OVER);
                prevRuns = updatedInn.totalRuns();
            }

            // Replaying the exact recorded sequence must produce identical final state
            MatchState replayed = engine.replay(
                    MatchState.initial(matchId, "TeamAlpha", "TeamBeta", "TeamAlpha", oversPerInnings),
                    recordedEvents);
            assertThat(replayed).isEqualTo(state);

            // Post-completion delivery must be rejected
            BallEvent extraBall = new BallEvent(
                    UUID.randomUUID(),
                    "after-end",
                    matchId,
                    2,
                    state.innings2().deliveries().size() + 1,
                    0,
                    1,
                    "X",
                    "Y",
                    "Z",
                    0,
                    0,
                    ExtraType.NONE,
                    0,
                    true,
                    false,
                    null,
                    null,
                    null,
                    Instant.now()
            );
            MatchState completedState = state;
            assertThatThrownBy(() -> engine.apply(completedState, extraBall))
                    .isInstanceOf(InvalidMatchStateException.class);
        }
    }

    @Test
    void noBallWithLegByesChargesOnlyPenaltyPlusBatterRunsToBowler() {
        UUID matchId = UUID.randomUUID();
        MatchEngine engine = new MatchEngine(MatchState.initial(matchId, "India", "England", "India", 20));

        // No-ball + 2 leg-byes (batterRuns=0, extras=3): total 3, bowler charged only 1
        BallEvent nbLegBye = new BallEvent(
                UUID.randomUUID(), "nb-lb-1", matchId, 1, 1, 0, 1,
                "Rohit", "Gill", "Archer", 0, 3, ExtraType.NO_BALL, 3, false,
                false, null, null, null, Instant.now());

        MatchState state = engine.apply(nbLegBye);
        assertThat(state.innings1().totalRuns()).isEqualTo(3);
        assertThat(state.innings1().legalBalls()).isEqualTo(0);
        assertThat(state.innings1().bowlers().get("Archer").runsConceded()).isEqualTo(1);
    }

    @Test
    void rejectsInconsistentTotalRunsAndInvalidNextBatter() {
        UUID matchId = UUID.randomUUID();
        MatchEngine engine = new MatchEngine(MatchState.initial(matchId, "India", "England", "India", 20));

        BallEvent badTotal = new BallEvent(
                UUID.randomUUID(), "bad-tot", matchId, 1, 1, 0, 1,
                "Rohit", "Gill", "Archer", 4, 0, ExtraType.NONE, 6, true,
                false, null, null, null, Instant.now());

        assertThatThrownBy(() -> engine.apply(badTotal))
                .isInstanceOf(UnsupportedCricketRuleException.class)
                .hasMessageContaining("Inconsistent totalRuns");

        BallEvent badNextBatter = new BallEvent(
                UUID.randomUUID(), "bad-next", matchId, 1, 1, 0, 1,
                "Rohit", "Gill", "Archer", 0, 0, ExtraType.NONE, 0, true,
                true, DismissalType.BOWLED, "Rohit", "Gill", Instant.now());

        assertThatThrownBy(() -> engine.apply(badNextBatter))
                .isInstanceOf(UnsupportedCricketRuleException.class)
                .hasMessageContaining("nextBatter");
    }
}
