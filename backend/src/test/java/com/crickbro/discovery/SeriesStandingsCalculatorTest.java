package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.discovery.SeriesStandingsCalculator.SeriesInningsInput;
import com.crickbro.discovery.SeriesStandingsCalculator.SeriesMatchInput;
import com.crickbro.discovery.SeriesStandingsCalculator.StandingsCalculationResult;
import com.crickbro.discovery.SeriesStandingsCalculator.TeamStandingRow;
import com.crickbro.domain.MatchOutcomeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SeriesStandingsCalculatorTest {

    @Test
    void multiTeamT20TournamentComputesIccAllOutNrrAndStandardPoints() {
        // Match 1: Alpha 180/4 (20.0 ov) beat Beta 120/10 all out in 14.3 ov (87 balls -> ICC uses full 120 balls = 20.0 ov!)
        SeriesMatchInput m1 = new SeriesMatchInput(
                UUID.randomUUID(), "Alpha", "Beta", MatchFormat.T20, 20, MatchOutcomeType.WIN, "Alpha",
                List.of(
                        new SeriesInningsInput(1, "Alpha", 180, 4, 120, false, true),
                        new SeriesInningsInput(2, "Beta", 120, 10, 87, false, true)
                )
        );
        // Match 2: Gamma 150/6 (20.0 ov) beat Beta 140/7 (20.0 ov)
        SeriesMatchInput m2 = new SeriesMatchInput(
                UUID.randomUUID(), "Gamma", "Beta", MatchFormat.T20, 20, MatchOutcomeType.WIN, "Gamma",
                List.of(
                        new SeriesInningsInput(1, "Gamma", 150, 6, 120, false, true),
                        new SeriesInningsInput(2, "Beta", 140, 7, 120, false, true)
                )
        );
        // Match 3: Alpha vs Gamma NO_RESULT (1 pt each, excluded from NRR)
        SeriesMatchInput m3 = new SeriesMatchInput(
                UUID.randomUUID(), "Alpha", "Gamma", MatchFormat.T20, 20, MatchOutcomeType.NO_RESULT, null,
                List.of()
        );

        StandingsCalculationResult result = SeriesStandingsCalculator.calculate(MatchFormat.T20, List.of(m1, m2, m3));

        assertThat(result.pointsAvailable()).isTrue();
        assertThat(result.nrrAvailable()).isTrue();
        assertThat(result.pointsRuleBasis()).isEqualTo("STANDARD_LIMITED_OVERS_2_1_0");
        assertThat(result.status()).isEqualTo("READY");
        assertThat(result.standings()).hasSize(3);

        // Alpha & Gamma tied on 3 pts; Alpha has higher NRR (+3.000 vs +0.500)
        TeamStandingRow first = result.standings().get(0);
        TeamStandingRow second = result.standings().get(1);
        TeamStandingRow third = result.standings().get(2);

        assertThat(first.teamName()).isEqualTo("Alpha");
        assertThat(first.points()).isEqualTo(3);
        assertThat(first.netRunRate()).isEqualTo(3.0);
        assertThat(first.netRunRateFormatted()).isEqualTo("+3.000");
        // Beta was all-out in 14.3 overs, so Alpha bowled against full 20.0 overs (120 balls) per ICC NRR
        assertThat(first.oversAgainst()).isEqualTo("20.0");

        assertThat(second.teamName()).isEqualTo("Gamma");
        assertThat(second.points()).isEqualTo(3);
        assertThat(second.netRunRate()).isEqualTo(0.5);

        assertThat(third.teamName()).isEqualTo("Beta");
        assertThat(third.points()).isEqualTo(0);
        assertThat(third.oversFor()).isEqualTo("40.0"); // 20.0 (all-out) + 20.0
        // Beta: (120 + 140) / 40 = 6.50 RPO vs (180 + 150) / 40 = 8.25 RPO -> -1.750
        assertThat(third.netRunRate()).isEqualTo(-1.75);
    }

    @Test
    void testSeriesNeverFabricatesPointsOrNrr() {
        SeriesMatchInput t1 = new SeriesMatchInput(
                UUID.randomUUID(), "India", "Australia", MatchFormat.TEST, null, MatchOutcomeType.WIN, "India",
                List.of(
                        new SeriesInningsInput(1, "India", 400, 10, 600, false, true),
                        new SeriesInningsInput(2, "Australia", 300, 10, 500, false, true)
                )
        );
        SeriesMatchInput t2 = new SeriesMatchInput(
                UUID.randomUUID(), "Australia", "India", MatchFormat.TEST, null, MatchOutcomeType.DRAW, null,
                List.of()
        );

        StandingsCalculationResult result = SeriesStandingsCalculator.calculate(MatchFormat.TEST, List.of(t1, t2));

        assertThat(result.status()).isEqualTo("SERIES_RECORD_ONLY");
        assertThat(result.pointsAvailable()).isFalse();
        assertThat(result.nrrAvailable()).isFalse();
        assertThat(result.pointsRuleBasis()).isEqualTo("TEST_SERIES_NO_POINTS");
        assertThat(result.standings()).allSatisfy(row -> {
            assertThat(row.points()).isNull();
            assertThat(row.netRunRate()).isNull();
            assertThat(row.netRunRateFormatted()).isEqualTo("N/A");
        });
        assertThat(result.seriesHeadline()).contains("India lead 1–0");
    }

    @Test
    void bilateralLimitedOversSeriesDoesNotFabricateTournamentPoints() {
        SeriesMatchInput odi = new SeriesMatchInput(
                UUID.randomUUID(), "TeamX", "TeamY", MatchFormat.ODI, 50, MatchOutcomeType.WIN, "TeamX",
                List.of(
                        new SeriesInningsInput(1, "TeamX", 300, 5, 300, false, true),
                        new SeriesInningsInput(2, "TeamY", 250, 10, 240, false, true)
                )
        );

        StandingsCalculationResult result = SeriesStandingsCalculator.calculate(MatchFormat.ODI, List.of(odi));

        assertThat(result.pointsAvailable()).isFalse();
        assertThat(result.nrrAvailable()).isTrue();
        assertThat(result.pointsRuleBasis()).isEqualTo("BILATERAL_HEAD_TO_HEAD");
        assertThat(result.standings().get(0).points()).isNull();
        assertThat(result.standings().get(0).netRunRate()).isEqualTo(1.0); // 6.00 - 5.00 = +1.000
    }

    @Test
    void incompleteBallDataIsHonestyMarkedPartialWithoutZeroDivision() {
        SeriesMatchInput missingBalls = new SeriesMatchInput(
                UUID.randomUUID(), "T1", "T2", MatchFormat.T20, 20, MatchOutcomeType.WIN, "T1",
                List.of()
        );

        StandingsCalculationResult result = SeriesStandingsCalculator.calculate(MatchFormat.T20, List.of(missingBalls));

        assertThat(result.status()).isEqualTo("PARTIAL_DATA");
        assertThat(result.nrrAvailable()).isFalse();
        assertThat(result.standings().get(0).netRunRate()).isNull();
        assertThat(result.standings().get(0).netRunRateFormatted()).isEqualTo("N/A");
    }

    @Test
    void mixedFormatSeriesNeverAppliesLimitedOversPointsOrBlendedNrr() {
        SeriesMatchInput testMatch = new SeriesMatchInput(
                UUID.randomUUID(), "TeamA", "TeamB", MatchFormat.TEST, null, MatchOutcomeType.DRAW, null,
                List.of()
        );
        SeriesMatchInput odiMatch = new SeriesMatchInput(
                UUID.randomUUID(), "TeamA", "TeamC", MatchFormat.ODI, 50, MatchOutcomeType.WIN, "TeamA",
                List.of(
                        new SeriesInningsInput(1, "TeamA", 300, 4, 300, false, true, null),
                        new SeriesInningsInput(2, "TeamC", 250, 8, 300, false, true, 301)
                )
        );

        StandingsCalculationResult result = SeriesStandingsCalculator.calculate(
                MatchFormat.OTHER, List.of(testMatch, odiMatch)
        );

        assertThat(result.pointsAvailable()).isFalse();
        assertThat(result.nrrAvailable()).isFalse();
        assertThat(result.pointsRuleBasis()).isEqualTo("MIXED_FORMAT_NO_POINTS");
        assertThat(result.status()).isEqualTo("SERIES_RECORD_ONLY");
        assertThat(result.standings()).allSatisfy(row -> {
            assertThat(row.points()).isNull();
            assertThat(row.netRunRate()).isNull();
            assertThat(row.netRunRateFormatted()).isEqualTo("N/A");
        });
    }

    @Test
    void dlsAndRevisedTargetMatchesAreExcludedFromNrrInsteadOfAssumingScheduledQuota() {
        // DLS shortened chase: TeamB bowled out in 8.2 overs (50 balls) chasing revised target 95 (not 181!)
        SeriesMatchInput dlsMatch = new SeriesMatchInput(
                UUID.randomUUID(), "TeamA", "TeamB", MatchFormat.T20, 20, MatchOutcomeType.WIN, "TeamA",
                List.of(
                        new SeriesInningsInput(1, "TeamA", 180, 4, 120, false, true, null),
                        new SeriesInningsInput(2, "TeamB", 80, 10, 50, false, true, 95)
                ),
                true
        );

        StandingsCalculationResult dlsOnly = SeriesStandingsCalculator.calculate(MatchFormat.T20, List.of(dlsMatch));
        assertThat(dlsOnly.nrrAvailable()).isFalse();
        assertThat(dlsOnly.status()).isEqualTo("PARTIAL_DATA");
        assertThat(dlsOnly.statusMessage()).contains("DLS");
        assertThat(dlsOnly.standings().get(0).netRunRate()).isNull();
        assertThat(dlsOnly.standings().get(0).netRunRateFormatted()).isEqualTo("N/A");

        // Revised target detected purely from targetRuns != inn1.runs + 1 alongside a normal match -> PARTIAL_NRR
        SeriesMatchInput normalMatch = new SeriesMatchInput(
                UUID.randomUUID(), "TeamA", "TeamC", MatchFormat.T20, 20, MatchOutcomeType.WIN, "TeamA",
                List.of(
                        new SeriesInningsInput(1, "TeamA", 160, 5, 120, false, true, null),
                        new SeriesInningsInput(2, "TeamC", 140, 8, 120, false, true, 161)
                ),
                false
        );
        SeriesMatchInput revisedTargetOnly = new SeriesMatchInput(
                UUID.randomUUID(), "TeamB", "TeamC", MatchFormat.T20, 20, MatchOutcomeType.WIN, "TeamB",
                List.of(
                        new SeriesInningsInput(1, "TeamB", 150, 6, 120, false, true, null),
                        new SeriesInningsInput(2, "TeamC", 100, 7, 60, false, true, 110)
                ),
                false
        );

        StandingsCalculationResult partial = SeriesStandingsCalculator.calculate(
                MatchFormat.T20, List.of(normalMatch, revisedTargetOnly)
        );
        assertThat(partial.nrrAvailable()).isTrue();
        assertThat(partial.status()).isEqualTo("PARTIAL_NRR");
        assertThat(partial.standings().stream().filter(r -> r.teamName().equals("TeamB")).findFirst().orElseThrow().netRunRate()).isNull();
        assertThat(partial.standings().stream().filter(r -> r.teamName().equals("TeamA")).findFirst().orElseThrow().netRunRate()).isEqualTo(1.0);
    }
}
