package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ModelCalibrationIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void calibrationReturnsInsufficientDataWhenEmptyAndComputesMetricsWithoutMixingHeuristicsOrPrivateMatches() throws Exception {
        // Empty ml_predictions -> INSUFFICIENT_DATA, mlEnabled == false
        mockMvc.perform(get("/api/intelligence/calibration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.mlEnabled").value(false))
                .andExpect(jsonPath("$.persistedCalibration").doesNotExist())
                .andExpect(jsonPath("$.heuristicBacktest").doesNotExist());

        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        List<MatchEntity> matches = new ArrayList<>();
        List<UUID> pubIds = new ArrayList<>();

        for (int i = 0; i < 5; i++) {
            UUID mId = UUID.randomUUID();
            pubIds.add(mId);
            matches.add(new MatchEntity(
                    mId, "CalA-" + tag, "CalB-" + tag, "CalA-" + tag, "MCG", LocalDate.of(2024, 3, 1 + i), 20,
                    MatchFormat.T20, "Cal Cup", "2024", String.valueOf(i + 1),
                    MatchOutcomeType.WIN, "CalA-" + tag, "Win",
                    "CRICSHEET", null, "cal-" + tag + "-" + i, null, true, null, now, now
            ));
        }

        UUID privId = UUID.randomUUID();
        MatchEntity priv = new MatchEntity(
                privId, "PrivA-" + tag, "PrivB-" + tag, "PrivA-" + tag, "MCG", LocalDate.of(2024, 3, 10), 20,
                MatchFormat.T20, "Priv Cup", "2024", "1", MatchOutcomeType.WIN, "PrivA-" + tag, "Win",
                "CRICSHEET", null, "cal-priv-" + tag, null, false, null, now, now
        );
        priv.setVisibility("PRIVATE");
        matches.add(priv);
        matchRepository.saveAllAndFlush(matches);

        // Insert unequal snapshot distribution:
        // Match 0 (A): 200 predictions at p=0.1 (Brier=0.81), Matches 1..4 (B..E): 5 predictions each at p=0.9 (Brier=0.01)
        // Plus excluded rows: 1 null prob, 1 invalid prob (1.5), and 1 TIE match prediction
        for (int i = 0; i < pubIds.size(); i++) {
            UUID mId = pubIds.get(i);
            int count = (i == 0) ? 200 : 5;
            double prob = (i == 0) ? 0.1 : 0.9;
            for (int j = 0; j < count; j++) {
                jdbcTemplate.update(
                        """
                        INSERT INTO ml_predictions (
                            id, match_id, innings_number, event_sequence,
                            model_name, model_version, model_source, fallback_used,
                            status, batting_win_prob, bowling_win_prob, draw_prob, created_at
                        ) VALUES (?, ?, 1, ?, 'win_probability', 'v1', 'PYTHON_ML', false, 'READY', ?, ?, 0.0, NOW())
                        """,
                        UUID.randomUUID(), mId, j + 1, prob, 1.0 - prob
                );
            }
        }
        // Excluded: missing probability & invalid probability on Match 0
        jdbcTemplate.update(
                """
                INSERT INTO ml_predictions (
                    id, match_id, innings_number, event_sequence,
                    model_name, model_version, model_source, fallback_used,
                    status, batting_win_prob, bowling_win_prob, draw_prob, created_at
                ) VALUES (?, ?, 1, 991, 'win_probability', 'v1', 'PYTHON_ML', false, 'INSUFFICIENT_DATA', NULL, NULL, NULL, NOW())
                """,
                UUID.randomUUID(), pubIds.get(0)
        );
        jdbcTemplate.update(
                """
                INSERT INTO ml_predictions (
                    id, match_id, innings_number, event_sequence,
                    model_name, model_version, model_source, fallback_used,
                    status, batting_win_prob, bowling_win_prob, draw_prob, created_at
                ) VALUES (?, ?, 1, 992, 'win_probability', 'v1', 'PYTHON_ML', false, 'READY', 1.5, 0.0, 0.0, NOW())
                """,
                UUID.randomUUID(), pubIds.get(0)
        );
        // Excluded: unsupported outcome (TIE)
        UUID tieId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                tieId, "TieA-" + tag, "TieB-" + tag, "TieA-" + tag, "MCG", LocalDate.of(2024, 3, 12), 20,
                MatchFormat.T20, "Cal Cup", "2024", "99", MatchOutcomeType.TIE, null, "Tie",
                "CRICSHEET", null, "cal-tie-" + tag, null, true, null, now, now
        ));
        jdbcTemplate.update(
                """
                INSERT INTO ml_predictions (
                    id, match_id, innings_number, event_sequence,
                    model_name, model_version, model_source, fallback_used,
                    status, batting_win_prob, bowling_win_prob, draw_prob, created_at
                ) VALUES (?, ?, 1, 1, 'win_probability', 'v1', 'PYTHON_ML', false, 'READY', 0.5, 0.5, 0.0, NOW())
                """,
                UUID.randomUUID(), tieId
        );
        // Private match prediction: must NEVER be examined or leaked
        jdbcTemplate.update(
                """
                INSERT INTO ml_predictions (
                    id, match_id, innings_number, event_sequence,
                    model_name, model_version, model_source, fallback_used,
                    status, batting_win_prob, bowling_win_prob, draw_prob, created_at
                ) VALUES (?, ?, 1, 1, 'win_probability', 'v1', 'PYTHON_ML', false, 'READY', 0.1, 0.9, 0.0, NOW())
                """,
                UUID.randomUUID(), privId
        );

        // Match-balanced Brier = (0.81 + 4 * 0.01) / 5 = 0.17 (Match A = 20% weight, NOT 90.9%!)
        // Snapshot-weighted Brier = (200 * 0.81 + 20 * 0.01) / 220 = 0.7373
        mockMvc.perform(get("/api/intelligence/calibration").param("format", "T20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_VERIFIABLE"))
                .andExpect(jsonPath("$.predictionTimingVerified").value(false))
                .andExpect(jsonPath("$.predictionTimingStatus").value("NOT_VERIFIABLE"))
                .andExpect(jsonPath("$.mlEnabled").value(false))
                .andExpect(jsonPath("$.persistedPredictionCoverage.matchesWithPredictions").value(5))
                .andExpect(jsonPath("$.persistedPredictionCoverage.totalPredictions").value(220))
                .andExpect(jsonPath("$.exclusionBreakdown.totalExamined").value(223))
                .andExpect(jsonPath("$.exclusionBreakdown.eligibleSnapshots").value(220))
                .andExpect(jsonPath("$.exclusionBreakdown.excludedSnapshots").value(3))
                .andExpect(jsonPath("$.exclusionBreakdown.missingProbability").value(1))
                .andExpect(jsonPath("$.exclusionBreakdown.invalidProbability").value(1))
                .andExpect(jsonPath("$.exclusionBreakdown.unsupportedOutcome").value(1))
                .andExpect(jsonPath("$.persistedCalibration.weightingMethodology").value("EQUAL_PER_MATCH"))
                .andExpect(jsonPath("$.persistedCalibration.brierScore").value(0.17))
                .andExpect(jsonPath("$.persistedCalibration.snapshotWeightedBrierScore").value(0.7373))
                .andExpect(jsonPath("$.persistedCalibration.calibrationBins.length()").value(10))
                .andExpect(jsonPath("$.heuristicBacktest").doesNotExist());
    }
}
