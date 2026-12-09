package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.IntelligenceModels.BatterContext;
import com.crickbro.intelligence.IntelligenceModels.BowlerQuotaState;
import com.crickbro.intelligence.IntelligenceModels.ConfidenceLevel;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MatchIntelligenceEngineTest {

    private final WinProbabilityService winProbService = new WinProbabilityService();
    private final BowlingAllocationPredictor allocationPredictor = new BowlingAllocationPredictor();
    private final KeyOverAnalyzer keyOverAnalyzer = new KeyOverAnalyzer(winProbService);

    private TacticalIntelligenceReport analyze(MatchSituation s) {
        var winProb = winProbService.evaluate(s);
        var alloc = allocationPredictor.predict(s);
        var keyOver = keyOverAnalyzer.analyze(s, alloc);
        return new TacticalIntelligenceReport(
                s.matchId(), s.matchTitle(), s.dataSource(),
                alloc.confidence(), alloc.confidenceReason(),
                winProb, s.bowlers(), alloc.allocations(),
                keyOver.keyOver(), keyOver.projections(),
                keyOver.tacticalExplanation(), java.time.Instant.now());
    }

    @Test
    void reservesAceBowlerForFinalOverAndDetectsKeyOpportunityOverDynamically() {
        // Classic scenario: 160/5, target 190, 17.0 overs, need 30 off 18 balls.
        // Bumrah (2 overs left, eco 5.5) vs Siraj (1 over left, eco 10.5).
        MatchSituation situation = new MatchSituation(
                "m-1", "MI vs RCB", MatchFormat.T20, 2, "RCB", "MI",
                160, 5, 102, 20, 190, 30, 9.41, 10.0, false,
                "PP Chawla",
                List.of(
                        new BowlerQuotaState("JJ Bumrah", 12, "2.0", 4, 12, "2.0", 11, 2, 5.5,
                                BowlingQuotaCalculator.computeBowlerQualityScore(12, 5.5, 2), false),
                        new BowlerQuotaState("Mohammed Siraj", 18, "3.0", 4, 6, "1.0", 31, 1, 10.33,
                                BowlingQuotaCalculator.computeBowlerQualityScore(18, 10.33, 1), false),
                        new BowlerQuotaState("HH Pandya", 24, "4.0", 4, 0, "0.0", 38, 1, 9.5, 0.0, false)
                ),
                List.of(
                        new BatterContext("V Kohli", 68, 44, 154.5),
                        new BatterContext("RM Patidar", 24, 14, 171.4)
                ),
                List.of(),
                "PROVIDER_LIVE"
        );

        TacticalIntelligenceReport report = analyze(situation);

        assertThat(report.predictedAllocations()).isNotEmpty();
        var topPlan = report.predictedAllocations().get(0);
        // Should respect no-consecutive-overs and Bumrah 18 & 20 with Siraj 19
        assertThat(topPlan.assignments()).hasSize(3);
        assertThat(topPlan.assignments().get(0).bowler()).isEqualTo("JJ Bumrah");
        assertThat(topPlan.assignments().get(1).bowler()).isEqualTo("Mohammed Siraj");
        assertThat(topPlan.assignments().get(2).bowler()).isEqualTo("JJ Bumrah");
        assertThat(report.keyOver()).isNotNull();
        assertThat(report.remainingOverProjections()).hasSize(3);
        assertThat(report.winProbability().battingWinProbability()).isBetween(1.0, 99.0);
        assertThat(report.winProbability().battingWinProbability() + report.winProbability().bowlingWinProbability())
                .isCloseTo(100.0, org.assertj.core.data.Offset.offset(0.2));
    }

    @Test
    void doesNotHardcodeOver19WhenWeakBowlerIsProjectedForOver18() {
        // Over 18 projected to high-economy bowler (1 over left) while ace has 2 overs left -> 18th is batting opportunity!
        MatchSituation situation = new MatchSituation(
                "m-2", "Team A vs Team B", MatchFormat.T20, 2, "Team B", "Team A",
                155, 4, 102, 20, 195, 40, 9.12, 13.33, false,
                "Ace Bowler", // Ace just bowled over 17 so CANNOT bowl over 18!
                List.of(
                        new BowlerQuotaState("Ace Bowler", 12, "2.0", 4, 12, "2.0", 10, 2, 5.0,
                                BowlingQuotaCalculator.computeBowlerQualityScore(12, 5.0, 2), false),
                        new BowlerQuotaState("Weak Bowler", 18, "3.0", 4, 6, "1.0", 36, 0, 12.0,
                                BowlingQuotaCalculator.computeBowlerQualityScore(18, 12.0, 0), false),
                        new BowlerQuotaState("Mid Bowler", 18, "3.0", 4, 6, "1.0", 24, 1, 8.0,
                                BowlingQuotaCalculator.computeBowlerQualityScore(18, 8.0, 1), false)
                ),
                List.of(new BatterContext("Finisher", 40, 20, 200.0)),
                List.of(),
                "PROVIDER_LIVE"
        );

        TacticalIntelligenceReport report = analyze(situation);
        var over18 = report.remainingOverProjections().get(0);
        // Ace Bowler just bowled over 17 so CANNOT bowl over 18!
        assertThat(over18.overNumber()).isEqualTo(18);
        assertThat(over18.projectedBowler()).isNotEqualTo("Ace Bowler");
        assertThat(report.keyOver().overNumber()).isNotEqualTo(19);
    }

    @Test
    void marksLowConfidenceWhenBowlerDataIsInsufficient() {
        MatchSituation sparse = new MatchSituation(
                "m-3", "Sparse Match", MatchFormat.T20, 1, "Team A", "Team B",
                12, 0, 6, 20, null, null, 12.0, null, false,
                "Bowler 1",
                List.of(new BowlerQuotaState("Bowler 1", 6, "1.0", 4, 18, "3.0", 12, 0, 12.0, -1.2, false)),
                List.of(),
                List.of(),
                "PROVIDER_LIVE"
        );

        TacticalIntelligenceReport report = analyze(sparse);
        assertThat(report.confidence()).isEqualTo(ConfidenceLevel.LOW);
        assertThat(report.confidenceReason()).contains("Insufficient");
    }

    @Test
    void winProbabilityIsMonotonicWithRespectToRunsRequiredAndWickets() {
        double easierChase = winProbService.computeWinProbability(MatchFormat.T20, 2, 165, 3, 102, 20, 185);
        double harderChase = winProbService.computeWinProbability(MatchFormat.T20, 2, 150, 3, 102, 20, 185);
        double fewerWickets = winProbService.computeWinProbability(MatchFormat.T20, 2, 165, 8, 102, 20, 185);

        assertThat(easierChase).isGreaterThan(harderChase);
        assertThat(easierChase).isGreaterThan(fewerWickets);
        assertThat(winProbService.computeWinProbability(MatchFormat.T20, 2, 185, 4, 110, 20, 185)).isEqualTo(100.0);
        assertThat(winProbService.computeWinProbability(MatchFormat.T20, 2, 180, 10, 110, 20, 185)).isEqualTo(0.0);
    }

    @Test
    void unbowledXiPriorDoesNotOutrankProvenBowlerAtTenRunEconomy() {
        double provenAtTen = BowlingQuotaCalculator.computeBowlerQualityScore(12, 10.0, 0);
        double unbowledPrior = BowlingQuotaCalculator.computeBowlerQualityScore(0, 0.0, 0);
        assertThat(unbowledPrior).isLessThan(provenAtTen);
        assertThat(unbowledPrior).isLessThan(-1.0);
    }

    @Test
    void handlesTestCricketUnlimitedOversWithDrawProbabilityAndTestEconomyBaseline() {
        MatchSituation testChase = new MatchSituation(
                "m-test-1", "India vs Australia (Test)", MatchFormat.TEST, 4, "India", "Australia",
                145, 4, 240, null, 280, 135, 3.63, null, false,
                "NM Lyon",
                List.of(
                        new BowlerQuotaState("PJ Cummins", 60, "10.0", null, 0, "Unlimited", 32, 2, 3.20,
                                BowlingQuotaCalculator.computeBowlerQualityScore(MatchFormat.TEST, 60, 3.20, 2), false),
                        new BowlerQuotaState("JR Hazlewood", 54, "9.0", null, 0, "Unlimited", 24, 1, 2.67,
                                BowlingQuotaCalculator.computeBowlerQualityScore(MatchFormat.TEST, 54, 2.67, 1), false),
                        new BowlerQuotaState("NM Lyon", 72, "12.0", null, 0, "Unlimited", 45, 1, 3.75,
                                BowlingQuotaCalculator.computeBowlerQualityScore(MatchFormat.TEST, 72, 3.75, 1), false)
                ),
                List.of(new BatterContext("Rishabh Pant", 48, 52, 92.3)),
                List.of(),
                "LOCAL_ENGINE"
        );

        TacticalIntelligenceReport report = analyze(testChase);

        assertThat(report.winProbability().drawProbability()).isNotNull();
        assertThat(report.winProbability().drawProbability()).isBetween(1.0, 95.0);
        double sum = report.winProbability().battingWinProbability()
                + report.winProbability().bowlingWinProbability()
                + report.winProbability().drawProbability();
        assertThat(sum).isCloseTo(100.0, org.assertj.core.data.Offset.offset(0.5));
        assertThat(report.predictedAllocations()).isNotEmpty();
        // Cummins just didn't bowl previous over (Lyon did), so over 41 should not force Cummins out or assign Lyon consecutively
        assertThat(report.predictedAllocations().get(0).assignments().get(0).bowler()).isNotEqualTo("NM Lyon");
        assertThat(report.keyOver()).isNotNull();
        assertThat(report.keyOver().expectedRuns()).isLessThan(6.0); // Test par ~3.3, NOT T20 8.8!
        assertThat(report.winProbability().modelNote()).containsIgnoringCase("Test");
    }
}
