package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.intelligence.BallInsightService.BallInsightReport;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BallInsightServiceTest {

    private final WinProbabilityService winProbabilityService = new WinProbabilityService();
    private final BowlingAllocationPredictor allocationPredictor = new BowlingAllocationPredictor();
    private final KeyOverAnalyzer keyOverAnalyzer = new KeyOverAnalyzer(winProbabilityService);
    private final BowlingQuotaCalculator quotaCalculator = new BowlingQuotaCalculator();
    private final BallInsightService ballInsightService = new BallInsightService(
            null,
            null,
            quotaCalculator,
            winProbabilityService,
            allocationPredictor,
            keyOverAnalyzer
    );

    @Test
    void computesAccurateChaseMathAndWhyThisBallMattersForOdiSituation() {
        MatchSituation situation = new MatchSituation(
                "live-1",
                "India vs Australia",
                MatchFormat.ODI,
                2,
                "India",
                "Australia",
                212,
                3,
                196, // 32.4 overs
                50,
                309,
                97,
                6.49,
                5.50,
                false,
                "Adam Zampa",
                List.of(
                        new BowlerQuotaState("Pat Cummins", 40, "6.4", 10, 20, "3.2", 42, 0, 6.30,
                                BowlingQuotaCalculator.computeBowlerQualityScore(MatchFormat.ODI, 40, 6.30, 0), true),
                        new BowlerQuotaState("Mitchell Starc", 42, "7.0", 10, 18, "3.0", 44, 1, 6.29,
                                BowlingQuotaCalculator.computeBowlerQualityScore(MatchFormat.ODI, 42, 6.29, 1), false),
                        new BowlerQuotaState("Adam Zampa", 42, "7.0", 10, 18, "3.0", 37, 1, 5.29,
                                BowlingQuotaCalculator.computeBowlerQualityScore(MatchFormat.ODI, 42, 5.29, 1), false)
                ),
                List.of(
                        new BatterContext("Virat Kohli", 54, 47, 114.89),
                        new BatterContext("KL Rahul", 31, 28, 110.71)
                ),
                List.of(),
                "PROVIDER_LIVE"
        );

        BallInsightReport report = ballInsightService.analyzeSituation(situation, 32, 4, List.of(), List.of());

        assertThat(report.overLabel()).isEqualTo("32.4");
        assertThat(report.runsRequired()).isEqualTo(97);
        assertThat(report.ballsRemaining()).isEqualTo(104); // 50*6 - 196 = 104
        assertThat(report.requiredRunRate()).isEqualTo(5.60); // (97 * 6.0) / 104 = 5.596 -> 5.60
        assertThat(report.whyThisBallMatters()).contains("97 runs");
        assertThat(report.whyThisBallMatters()).contains("104 balls");
        assertThat(report.whyThisBallMatters()).contains("Pat Cummins");
        assertThat(report.boundaryWinProbDelta()).isGreaterThan(0.0);
        assertThat(report.wicketWinProbDelta()).isLessThan(0.0);
        assertThat(report.mostProbableMoves()).isNotEmpty();
    }

    @Test
    void reconstructsPartnershipsAndFallOfWicketsFromLocalDeliveries() {
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();
        MatchState state = MatchState.initialLimitedOvers(matchId, "India", "Australia", "India", 20, MatchFormat.T20);
        Instant t = Instant.now();

        state = engine.apply(state, new BallEvent(
                UUID.randomUUID(), "k1", matchId, 1, 1, 0, 1,
                "Rohit Sharma", "Shubman Gill", "Mitchell Starc",
                4, 0, ExtraType.NONE, 4, true, false, null, null, null, t));
        state = engine.apply(state, new BallEvent(
                UUID.randomUUID(), "k2", matchId, 1, 2, 0, 2,
                "Rohit Sharma", "Shubman Gill", "Mitchell Starc",
                0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, "Rohit Sharma", "Virat Kohli", t));
        state = engine.apply(state, new BallEvent(
                UUID.randomUUID(), "k3", matchId, 1, 3, 0, 3,
                "Virat Kohli", "Shubman Gill", "Mitchell Starc",
                6, 0, ExtraType.NONE, 6, true, false, null, null, null, t));

        BallInsightReport report = ballInsightService.analyzeLocalMatchState(state, null, null);

        assertThat(report.fallOfWickets()).hasSize(1);
        assertThat(report.fallOfWickets().get(0).batter()).isEqualTo("Rohit Sharma");
        assertThat(report.fallOfWickets().get(0).score()).isEqualTo(4);
        assertThat(report.fallOfWickets().get(0).overs()).isEqualTo("0.2");

        assertThat(report.partnerships()).hasSize(2);
        assertThat(report.partnerships().get(0).runs()).isEqualTo(4);
        assertThat(report.partnerships().get(0).balls()).isEqualTo(2);
        assertThat(report.partnerships().get(1).runs()).isEqualTo(6);
        assertThat(report.partnerships().get(1).balls()).isEqualTo(1);
        assertThat(report.partnerships().get(1).unbroken()).isTrue();
    }
}
