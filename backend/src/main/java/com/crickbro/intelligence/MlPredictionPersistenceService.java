package com.crickbro.intelligence;

import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persists Stage 2 Win Probability predictions and reads versioned ML evaluation benchmarks
 * from V7 tables (ml_predictions, ml_model_versions, ml_evaluations) under existing RLS rules.
 */
@Service
public class MlPredictionPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(MlPredictionPersistenceService.class);
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public MlPredictionPersistenceService(@Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void persistPrediction(String rawMatchId, int inningsNumber, WinProbabilityReport report) {
        if (jdbcTemplate == null || rawMatchId == null || report == null) {
            return;
        }
        UUID matchUuid;
        try {
            matchUuid = UUID.fromString(rawMatchId);
        } catch (IllegalArgumentException ex) {
            // Live provider matches do not have local canonical UUID rows in matches
            return;
        }

        try {
            Integer matchExists = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE id = ?",
                    Integer.class,
                    matchUuid
            );
            if (matchExists == null || matchExists == 0) {
                return;
            }
            boolean hasPrediction = report.modelSource() == ModelSource.PYTHON_ML
                    || report.modelSource() == ModelSource.HEURISTIC_FALLBACK;
            Double batProb = hasPrediction ? report.battingWinProbability() : null;
            Double bowlProb = hasPrediction ? report.bowlingWinProbability() : null;
            Double drawProb = hasPrediction ? report.drawProbability() : null;

            jdbcTemplate.update(
                    """
                    INSERT INTO ml_predictions (
                        id, match_id, innings_number, event_sequence,
                        model_name, model_version, model_source, fallback_used,
                        status, batting_win_prob, bowling_win_prob, draw_prob, created_at
                    ) VALUES (?, ?, ?, NULL, 'win_probability', ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    matchUuid,
                    Math.max(1, Math.min(4, inningsNumber)),
                    report.modelVersion(),
                    report.modelSource().name(),
                    report.fallbackUsed(),
                    report.modelSource().name(),
                    batProb,
                    bowlProb,
                    drawProb,
                    OffsetDateTime.now()
            );
        } catch (Exception ex) {
            log.warn("Skipped ml_predictions persistence for match {}: {}", matchUuid, ex.getMessage());
        }
    }

    public List<Map<String, Object>> listModelEvaluations() {
        if (jdbcTemplate == null) {
            return List.of();
        }
        return jdbcTemplate.queryForList(
                """
                SELECT
                    v.model_name,
                    v.version,
                    v.algorithm,
                    v.feature_schema_version,
                    v.sha256_checksum,
                    v.promoted,
                    v.promotion_reason,
                    e.format,
                    e.split_name,
                    e.sample_count,
                    e.match_count,
                    e.brier_score,
                    e.log_loss,
                    e.ece,
                    e.baseline_brier,
                    e.baseline_log_loss,
                    e.baseline_ece,
                    e.beats_baseline,
                    e.created_at
                FROM ml_model_versions v
                LEFT JOIN ml_evaluations e ON e.model_version_id = v.id
                ORDER BY v.created_at DESC, e.format ASC
                """
        );
    }
}
