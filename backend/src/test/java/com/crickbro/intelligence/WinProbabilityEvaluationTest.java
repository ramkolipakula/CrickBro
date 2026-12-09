package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchEngine;
import com.crickbro.intelligence.WinProbabilityEvaluator.WinProbabilityEvaluationReport;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WinProbabilityEvaluationTest {

    @Test
    void evaluatesBacktestingMetricsCalibrationBinsAndFormatSplitsOnOfflineMultiFormatPack() throws Exception {
        CricsheetParser parser = new CricsheetParser(new ObjectMapper());
        WinProbabilityService winProb = new WinProbabilityService();
        BowlingQuotaCalculator quotaCalc = new BowlingQuotaCalculator();
        WinProbabilityEvaluator evaluator = new WinProbabilityEvaluator(new MatchEngine(), winProb, quotaCalc, null, parser);

        List<String> fixtures = List.of(
                "datasets/eval/eval_t20_chase_win.json",
                "datasets/eval/eval_t20_defend_win.json",
                "datasets/eval/eval_odi_chase_win.json",
                "datasets/eval/eval_test_draw.json"
        );
        List<ParsedCricsheetMatch> parsedMatches = fixtures.stream().map(path -> {
            try {
                String json = new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
                return parser.parse(json, UUID.randomUUID());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).toList();

        WinProbabilityEvaluationReport report = evaluator.evaluateParsedMatches(
                parsedMatches,
                null,
                "Offline Verification Dataset Pack (4 deterministic multi-format synthetic Cricsheet fixtures)"
        );

        assertThat(report.totalMatchesEvaluated()).isEqualTo(4);
        assertThat(report.totalSnapshotsEvaluated()).isGreaterThanOrEqualTo(6);
        assertThat(report.brierScore()).isBetween(0.0, 1.0);
        assertThat(report.logLoss()).isGreaterThan(0.0);
        assertThat(report.expectedCalibrationError()).isBetween(0.0, 1.0);
        assertThat(report.calibrationBins()).hasSize(10);
        int binTotalCount = report.calibrationBins().stream().mapToInt(WinProbabilityEvaluator.CalibrationBin::count).sum();
        assertThat(binTotalCount).isEqualTo(report.totalSnapshotsEvaluated());
        assertThat(report.formatBreakdown().stream().map(WinProbabilityEvaluator.FormatEvaluationStats::format))
                .contains(MatchFormat.T20, MatchFormat.ODI, MatchFormat.TEST);
        assertThat(report.phaseBreakdown()).isNotEmpty();
        assertThat(report.honestyDisclaimer()).containsIgnoringCase("backtest");
    }
}
