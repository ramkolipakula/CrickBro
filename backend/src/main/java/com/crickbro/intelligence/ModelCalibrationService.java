package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.intelligence.WinProbabilityEvaluator.CalibrationBin;
import com.crickbro.intelligence.WinProbabilityEvaluator.WinProbabilityEvaluationReport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Evaluates persisted V7 ml_predictions and ml_evaluations against decided PUBLIC canonical matches
 * using chronological, match-grouped, equal-per-match weighted methodology.
 *
 * Prediction-time integrity note: V1-V9 matches schema has no authoritative result_finalized_at /
 * completed_at timestamp, so pre-result timing is NOT_VERIFIABLE and surfaced explicitly.
 */
@Service
public class ModelCalibrationService {

    public static final int MIN_CALIBRATION_MATCHES = 5;
    public static final int MIN_CALIBRATION_SNAPSHOTS = 25;
    private static final String TIMING_LIMITATION_NOTE =
            "V1-V9 matches schema lacks a result_finalized_at / completed_at timestamp; "
                    + "persisted prediction timing is NOT_VERIFIABLE and cannot be certified as pre-result calibration. "
                    + "Requires additive matches.completed_at or lifecycle event timestamp in a future approved migration.";

    private final NamedParameterJdbcTemplate namedJdbc;
    private final MlPredictionPersistenceService persistenceService;
    private final WinProbabilityEvaluator winProbabilityEvaluator;
    private final boolean mlEnabled;

    @Autowired
    public ModelCalibrationService(
            @Autowired(required = false) NamedParameterJdbcTemplate namedJdbc,
            @Autowired(required = false) MlPredictionPersistenceService persistenceService,
            @Autowired(required = false) WinProbabilityEvaluator winProbabilityEvaluator,
            @Value("${crickbro.ml.enabled:false}") boolean mlEnabled
    ) {
        this.namedJdbc = namedJdbc;
        this.persistenceService = persistenceService;
        this.winProbabilityEvaluator = winProbabilityEvaluator;
        this.mlEnabled = mlEnabled;
    }

    @Transactional(readOnly = true)
    public ModelCalibrationReport getCalibrationReport(String rawFormat, boolean includeHeuristicBacktest) {
        MatchFormat fmt = parseFormat(rawFormat);
        List<Map<String, Object>> offlineEvals = persistenceService != null
                ? persistenceService.listModelEvaluations()
                : List.of();

        int promotedCount = 0;
        String promotedVersion = null;
        for (Map<String, Object> row : offlineEvals) {
            if (Boolean.TRUE.equals(row.get("promoted"))) {
                promotedCount++;
                if (promotedVersion == null && row.get("version") != null) {
                    promotedVersion = row.get("version").toString();
                }
            }
        }

        WinProbabilityEvaluationReport heuristicReport = (includeHeuristicBacktest && winProbabilityEvaluator != null)
                ? winProbabilityEvaluator.evaluateArchive(fmt != null ? fmt.name() : null)
                : null;

        if (namedJdbc == null) {
            return new ModelCalibrationReport(
                    "INSUFFICIENT_DATA",
                    "Database unavailable for calibration evaluation.",
                    false,
                    "NOT_VERIFIABLE",
                    TIMING_LIMITATION_NOTE,
                    mlEnabled,
                    promotedCount,
                    promotedVersion,
                    new PredictionCoverageDto(0, 0, 0, 0.0),
                    new ExclusionBreakdownDto(0, 0, 0, 0, 0, 0, 0, 0),
                    null,
                    offlineEvals,
                    heuristicReport,
                    "Persisted ML calibration and heuristic backtests are strictly separated."
            );
        }

        StringBuilder baseWhere = new StringBuilder("""
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (fmt != null) {
            baseWhere.append(" AND m.format = :format ");
            params.addValue("format", fmt.name());
        }

        Integer decidedCountObj = namedJdbc.queryForObject(
                "SELECT COUNT(*) FROM matches m " + baseWhere + " AND m.outcome_type IN ('WIN', 'DRAW')",
                params,
                Integer.class
        );
        int totalDecidedMatches = decidedCountObj != null ? decidedCountObj : 0;

        String allPredsSql = """
                SELECT
                    p.match_id,
                    m.format,
                    m.outcome_type,
                    m.winner_team,
                    m.batting_first_team,
                    p.innings_number,
                    p.model_source,
                    p.batting_win_prob
                FROM ml_predictions p
                JOIN matches m ON m.id = p.match_id
                """ + baseWhere + """
                ORDER BY m.match_date ASC NULLS LAST, m.created_at ASC, p.match_id ASC, p.created_at ASC
                LIMIT 10000
                """;

        List<RawPredRow> allRows = namedJdbc.query(allPredsSql, params, (rs, rowNum) -> {
            double rawProb = rs.getDouble("batting_win_prob");
            Double prob = rs.wasNull() ? null : rawProb;
            return new RawPredRow(
                    rs.getObject("match_id", UUID.class),
                    rs.getString("format"),
                    rs.getString("outcome_type"),
                    rs.getString("winner_team"),
                    rs.getString("batting_first_team"),
                    rs.getInt("innings_number"),
                    rs.getString("model_source"),
                    prob
            );
        });

        int missingProb = 0;
        int invalidProb = 0;
        int unsupportedOutcome = 0;
        int missingActual = 0;
        List<PredRow> eligible = new ArrayList<>();

        for (RawPredRow r : allRows) {
            if (r.battingWinProb() == null) {
                missingProb++;
            } else if (Double.isNaN(r.battingWinProb()) || r.battingWinProb() < 0.0 || r.battingWinProb() > 1.0) {
                invalidProb++;
            } else if (!"WIN".equalsIgnoreCase(r.outcomeType()) && !"DRAW".equalsIgnoreCase(r.outcomeType())) {
                unsupportedOutcome++;
            } else if ("WIN".equalsIgnoreCase(r.outcomeType())
                    && (r.winnerTeam() == null || r.winnerTeam().isBlank()
                    || r.battingFirstTeam() == null || r.battingFirstTeam().isBlank())) {
                missingActual++;
            } else {
                eligible.add(new PredRow(
                        r.matchId(), r.format(), r.outcomeType(), r.winnerTeam(),
                        r.battingFirstTeam(), r.inningsNumber(), r.modelSource(), r.battingWinProb()
                ));
            }
        }

        int matchesWithPreds = (int) eligible.stream().map(PredRow::matchId).distinct().count();
        int excludedTotal = missingProb + invalidProb + unsupportedOutcome + missingActual;
        ExclusionBreakdownDto exclusions = new ExclusionBreakdownDto(
                allRows.size(),
                eligible.size(),
                matchesWithPreds,
                excludedTotal,
                missingProb,
                invalidProb,
                unsupportedOutcome,
                missingActual
        );

        double coveragePct = totalDecidedMatches > 0
                ? Math.round((matchesWithPreds * 10000.0) / totalDecidedMatches) / 100.0
                : 0.0;
        PredictionCoverageDto coverage = new PredictionCoverageDto(
                totalDecidedMatches,
                matchesWithPreds,
                eligible.size(),
                coveragePct
        );

        if (matchesWithPreds < MIN_CALIBRATION_MATCHES || eligible.size() < MIN_CALIBRATION_SNAPSHOTS) {
            String msg = eligible.isEmpty()
                    ? "No eligible persisted predictions found for decided canonical public matches (crickbro.ml.enabled=" + mlEnabled + ")."
                    : "Insufficient persisted prediction sample (" + matchesWithPreds + " matches / " + eligible.size()
                    + " snapshots; minimum " + MIN_CALIBRATION_MATCHES + " matches and " + MIN_CALIBRATION_SNAPSHOTS + " snapshots required).";
            return new ModelCalibrationReport(
                    "INSUFFICIENT_DATA",
                    msg,
                    false,
                    "NOT_VERIFIABLE",
                    TIMING_LIMITATION_NOTE,
                    mlEnabled,
                    promotedCount,
                    promotedVersion,
                    coverage,
                    exclusions,
                    null,
                    offlineEvals,
                    heuristicReport,
                    "Persisted ML calibration and heuristic backtests are strictly separated; no synthetic predictions generated."
            );
        }

        PersistedCalibrationMetrics metrics = computeMatchBalancedMetrics(eligible);
        return new ModelCalibrationReport(
                "NOT_VERIFIABLE",
                "Computed match-balanced diagnostics across " + eligible.size() + " snapshots (" + matchesWithPreds
                        + " matches), but pre-result timing integrity is NOT_VERIFIABLE in V1-V9 schema.",
                false,
                "NOT_VERIFIABLE",
                TIMING_LIMITATION_NOTE,
                mlEnabled,
                promotedCount,
                promotedVersion,
                coverage,
                exclusions,
                metrics,
                offlineEvals,
                heuristicReport,
                "Equal-per-match weighted evaluation over PUBLIC canonical matches; heuristic backtest kept strictly separate."
        );
    }

    /**
     * Equal-per-match weighting: each match m with k_m snapshots assigns weight w = 1/k_m to each snapshot,
     * so every match contributes equally (1/M) regardless of snapshot frequency.
     * Also records raw snapshot-weighted averages separately for transparency.
     */
    private PersistedCalibrationMetrics computeMatchBalancedMetrics(List<PredRow> rows) {
        Map<UUID, List<PredRow>> byMatch = new LinkedHashMap<>();
        Map<String, List<PredRow>> bySource = new LinkedHashMap<>();
        Map<String, List<PredRow>> byFormat = new LinkedHashMap<>();
        for (PredRow r : rows) {
            byMatch.computeIfAbsent(r.matchId(), k -> new ArrayList<>()).add(r);
            bySource.computeIfAbsent(r.modelSource() != null ? r.modelSource() : "UNKNOWN", k -> new ArrayList<>()).add(r);
            byFormat.computeIfAbsent(r.format() != null ? r.format() : "UNKNOWN", k -> new ArrayList<>()).add(r);
        }

        int mCount = byMatch.size();
        double balancedBrierSum = 0.0;
        double balancedLogLossSum = 0.0;
        double balancedAccSum = 0.0;

        double rawBrierSum = 0.0;
        double rawLogLossSum = 0.0;

        int[] binRawCount = new int[10];
        double[] binWeightSum = new double[10];
        double[] binWeightedProbSum = new double[10];
        double[] binWeightedActualSum = new double[10];

        for (List<PredRow> matchRows : byMatch.values()) {
            double k = matchRows.size();
            double w = 1.0 / k;
            double mBrier = 0.0;
            double mLog = 0.0;
            double mAcc = 0.0;

            for (PredRow r : matchRows) {
                double p = Math.max(1e-6, Math.min(1.0 - 1e-6, r.battingWinProb()));
                double y = actualOutcome(r);
                double sq = (p - y) * (p - y);
                double ll = -(y * Math.log(p) + (1.0 - y) * Math.log(1.0 - p));
                double hit = ((p >= 0.5 && y == 1.0) || (p < 0.5 && y == 0.0)) ? 1.0 : 0.0;

                mBrier += sq;
                mLog += ll;
                mAcc += hit;

                rawBrierSum += sq;
                rawLogLossSum += ll;

                int bin = Math.min(9, Math.max(0, (int) Math.floor(p * 10.0)));
                binRawCount[bin]++;
                binWeightSum[bin] += w;
                binWeightedProbSum[bin] += w * p;
                binWeightedActualSum[bin] += w * y;
            }
            balancedBrierSum += (mBrier / k);
            balancedLogLossSum += (mLog / k);
            balancedAccSum += (mAcc / k);
        }

        double brier = round4(balancedBrierSum / mCount);
        double logLoss = round4(balancedLogLossSum / mCount);
        double accuracy = round4(balancedAccSum / mCount);

        double snapBrier = round4(rawBrierSum / rows.size());
        double snapLogLoss = round4(rawLogLossSum / rows.size());

        List<CalibrationBin> bins = new ArrayList<>();
        double ece = 0.0;
        for (int i = 0; i < 10; i++) {
            double low = i / 10.0;
            double high = (i + 1) / 10.0;
            double wSum = binWeightSum[i];
            double meanP = wSum > 0 ? round4(binWeightedProbSum[i] / wSum) : 0.0;
            double actual = wSum > 0 ? round4(binWeightedActualSum[i] / wSum) : 0.0;
            if (wSum > 0) {
                ece += (wSum / mCount) * Math.abs(meanP - actual);
            }
            bins.add(new CalibrationBin(String.format(Locale.ROOT, "%.1f-%.1f", low, high), low, high, binRawCount[i], meanP, actual));
        }

        List<CalibrationSliceDto> sourceSlices = bySource.entrySet().stream()
                .map(e -> sliceFor(e.getKey(), e.getValue()))
                .toList();
        List<CalibrationSliceDto> formatSlices = byFormat.entrySet().stream()
                .map(e -> sliceFor(e.getKey(), e.getValue()))
                .toList();

        return new PersistedCalibrationMetrics(
                "EQUAL_PER_MATCH",
                mCount,
                rows.size(),
                brier,
                logLoss,
                round4(ece),
                accuracy,
                snapBrier,
                snapLogLoss,
                bins,
                sourceSlices,
                formatSlices
        );
    }

    private CalibrationSliceDto sliceFor(String key, List<PredRow> slice) {
        Map<UUID, List<PredRow>> byMatch = new LinkedHashMap<>();
        for (PredRow r : slice) {
            byMatch.computeIfAbsent(r.matchId(), k -> new ArrayList<>()).add(r);
        }
        double sb = 0.0;
        double sl = 0.0;
        for (List<PredRow> mRows : byMatch.values()) {
            double mb = 0.0;
            double ml = 0.0;
            for (PredRow r : mRows) {
                double p = Math.max(1e-6, Math.min(1.0 - 1e-6, r.battingWinProb()));
                double y = actualOutcome(r);
                mb += (p - y) * (p - y);
                ml += -(y * Math.log(p) + (1.0 - y) * Math.log(1.0 - p));
            }
            sb += mb / mRows.size();
            sl += ml / mRows.size();
        }
        int matches = byMatch.size();
        return new CalibrationSliceDto(key, matches, slice.size(), round4(sb / matches), round4(sl / matches));
    }

    private static double actualOutcome(PredRow r) {
        if ("DRAW".equalsIgnoreCase(r.outcomeType())) {
            return 0.5;
        }
        boolean batFirstWon = r.winnerTeam().trim().equalsIgnoreCase(r.battingFirstTeam().trim());
        boolean isSecondInnings = r.inningsNumber() % 2 == 0;
        return (isSecondInnings ? !batFirstWon : batFirstWon) ? 1.0 : 0.0;
    }

    private static MatchFormat parseFormat(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw.trim())) {
            return null;
        }
        try {
            return MatchFormat.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported format: " + raw);
        }
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private record RawPredRow(
            UUID matchId, String format, String outcomeType, String winnerTeam,
            String battingFirstTeam, int inningsNumber, String modelSource, Double battingWinProb) {}

    private record PredRow(
            UUID matchId, String format, String outcomeType, String winnerTeam,
            String battingFirstTeam, int inningsNumber, String modelSource, double battingWinProb) {}

    public record PredictionCoverageDto(
            int totalDecidedCanonicalMatches,
            int matchesWithPredictions,
            int totalPredictions,
            double coveragePercentage
    ) {}

    public record ExclusionBreakdownDto(
            int totalExamined,
            int eligibleSnapshots,
            int distinctMatches,
            int excludedSnapshots,
            int missingProbability,
            int invalidProbability,
            int unsupportedOutcome,
            int missingActualResult
    ) {}

    public record CalibrationSliceDto(
            String key,
            int matchesCount,
            int predictionsCount,
            double brierScore,
            double logLoss
    ) {}

    public record PersistedCalibrationMetrics(
            String weightingMethodology,
            int distinctMatches,
            int eligibleSnapshots,
            double brierScore,
            double logLoss,
            double expectedCalibrationError,
            double accuracyAt50Percent,
            double snapshotWeightedBrierScore,
            double snapshotWeightedLogLoss,
            List<CalibrationBin> calibrationBins,
            List<CalibrationSliceDto> byModelSource,
            List<CalibrationSliceDto> byFormat
    ) {}

    public record ModelCalibrationReport(
            String status,
            String statusMessage,
            boolean predictionTimingVerified,
            String predictionTimingStatus,
            String predictionTimingNote,
            boolean mlEnabled,
            int promotedModelCount,
            String promotedModelVersion,
            PredictionCoverageDto persistedPredictionCoverage,
            ExclusionBreakdownDto exclusionBreakdown,
            PersistedCalibrationMetrics persistedCalibration,
            List<Map<String, Object>> offlineEvaluations,
            WinProbabilityEvaluationReport heuristicBacktest,
            String honestyDisclaimer
    ) {}
}
