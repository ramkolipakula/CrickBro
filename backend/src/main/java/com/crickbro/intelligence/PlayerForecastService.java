package com.crickbro.intelligence;

import com.crickbro.discovery.DiscoveryService;
import com.crickbro.discovery.DiscoveryService.PlayerFormatStatsDto;
import com.crickbro.discovery.DiscoveryService.PlayerInningsScoreDto;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.intelligence.MlInferenceClient.PlayerForecastMlOutcome;
import com.crickbro.intelligence.MlInferenceClient.PlayerForecastMlRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Orchestrates independent BATTING / BOWLING player performance forecasts.
 * Enforces >= 10 innings AND >= 60 balls per format/task and preserves
 * STAGE1_DETERMINISTIC_FALLBACK when crickbro.ml.enabled=false or ML fails.
 */
@Service
public class PlayerForecastService {

    public static final int MIN_INNINGS = 10;
    public static final int MIN_BALLS = 60;

    private static final Set<String> SUPPORTED_FORMATS = Set.of("T20", "ODI", "TEST");
    private static final Set<String> SUPPORTED_TASKS = Set.of("BATTING", "BOWLING");
    private static final Set<String> SUPPORTED_HORIZONS = Set.of("NEXT_1_MATCH", "ROLLING_5_MATCH");

    private static final String DETERMINISTIC_DISCLAIMER =
            "Stage 1 deterministic historical per-innings average; not an ML prediction or guarantee.";
    private static final String ML_DISCLAIMER =
            "Probabilistic out-of-sample projection; not a causal explanation or guarantee.";

    private final DiscoveryService discoveryService;
    private final MlInferenceClient mlInferenceClient;
    @Autowired(required = false)
    private ModelRegistrySyncService registrySyncService;

    @Autowired
    public PlayerForecastService(DiscoveryService discoveryService, MlInferenceClient mlInferenceClient) {
        this.discoveryService = discoveryService;
        this.mlInferenceClient = mlInferenceClient;
    }

    public void setRegistrySyncService(ModelRegistrySyncService registrySyncService) {
        this.registrySyncService = registrySyncService;
    }

    public PlayerForecastReport forecastForPlayer(
            String playerName,
            String rawFormat,
            String rawTask,
            String rawHorizon
    ) {
        String cleanName = playerName != null ? playerName.trim() : "";
        String format = normalizeOrDefault(rawFormat, "T20");
        String task = normalizeOrDefault(rawTask, "BATTING");
        String horizon = normalizeOrDefault(rawHorizon, "NEXT_1_MATCH");

        String validationError = validateParameters(cleanName, format, task, horizon);
        if (validationError != null) {
            return insufficientData(cleanName, format, task, horizon, 0, 0, validationError);
        }

        if (discoveryService == null) {
            return unavailable(cleanName, format, task, horizon, 0, 0, "Archive discovery service is unavailable.");
        }

        PlayerProfileDto profile = discoveryService.getPlayerProfile(cleanName, format, null);
        if (profile == null || "AMBIGUOUS".equalsIgnoreCase(profile.status())) {
            String reason = profile != null && profile.statusMessage() != null
                    ? profile.statusMessage()
                    : "Player resolution failed or was ambiguous.";
            return insufficientData(cleanName, format, task, horizon, 0, 0, reason);
        }
        if (!profile.hasArchiveData()) {
            return insufficientData(
                    profile.name() != null && !profile.name().isBlank() ? profile.name() : cleanName,
                    format, task, horizon, 0, 0,
                    profile.statusMessage() != null ? profile.statusMessage()
                            : "No canonical public archive data found for format " + format + "."
            );
        }

        PlayerFormatStatsDto fmtStats = profile.byFormat() != null
                ? profile.byFormat().stream()
                    .filter(s -> format.equalsIgnoreCase(s.format()))
                    .findFirst()
                    .orElse(null)
                : null;
        if (fmtStats == null) {
            return insufficientData(
                    profile.name(), format, task, horizon, 0, 0,
                    "No format-specific archive evidence for " + format + "."
            );
        }

        String playerId = profile.canonicalName() != null && !profile.canonicalName().isBlank()
                ? profile.canonicalName()
                : profile.name();

        if ("BATTING".equals(task)) {
            int innings = fmtStats.inningsBatted();
            int balls = fmtStats.ballsFaced();
            double careerMean = innings > 0 ? round4((double) fmtStats.runs() / innings) : 0.0;
            double last5Mean = computeRecentBattingMean(profile.recentScores(), format, careerMean);
            double priorBallsMean = innings > 0 ? round4((double) balls / innings) : 0.0;
            return forecastFromSnapshot(new PlayerForecastSnapshot(
                    playerId, format, task, horizon, innings, balls,
                    careerMean, last5Mean, careerMean, priorBallsMean, fmtStats.strikeRate()
            ));
        }

        int bowlInnings = fmtStats.bowlingInnings();
        int legalBalls = fmtStats.bowlingBalls();
        double careerWicketsMean = bowlInnings > 0 ? round4((double) fmtStats.wickets() / bowlInnings) : 0.0;
        double priorBallsMean = bowlInnings > 0 ? round4((double) legalBalls / bowlInnings) : 0.0;
        return forecastFromSnapshot(new PlayerForecastSnapshot(
                playerId, format, task, horizon, bowlInnings, legalBalls,
                careerWicketsMean, careerWicketsMean, careerWicketsMean, priorBallsMean, fmtStats.bowlingEconomy()
        ));
    }

    public PlayerForecastReport forecastFromSnapshot(PlayerForecastSnapshot snapshot) {
        if (snapshot == null) {
            return insufficientData("", "T20", "BATTING", "NEXT_1_MATCH", 0, 0, "Snapshot is missing.");
        }
        String playerId = snapshot.playerId() != null ? snapshot.playerId().trim() : "";
        String format = normalizeOrDefault(snapshot.format(), "T20");
        String task = normalizeOrDefault(snapshot.task(), "BATTING");
        String horizon = normalizeOrDefault(snapshot.horizon(), "NEXT_1_MATCH");

        String validationError = validateParameters(playerId, format, task, horizon);
        if (validationError != null) {
            return insufficientData(playerId, format, task, horizon, snapshot.inningsCount(), snapshot.ballsCount(), validationError);
        }

        if (snapshot.inningsCount() < MIN_INNINGS || snapshot.ballsCount() < MIN_BALLS) {
            return insufficientData(
                    playerId, format, task, horizon,
                    snapshot.inningsCount(), snapshot.ballsCount(),
                    task + " requires >= " + MIN_INNINGS + " innings and >= " + MIN_BALLS
                            + " balls in " + format + " (got innings=" + snapshot.inningsCount()
                            + ", balls=" + snapshot.ballsCount() + ")."
            );
        }

        double deterministicMean = round4(snapshot.careerMean());

        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return new PlayerForecastReport(
                    "OK",
                    "STAGE1_DETERMINISTIC_FALLBACK",
                    playerId,
                    format,
                    task,
                    horizon,
                    snapshot.inningsCount(),
                    snapshot.ballsCount(),
                    deterministicMean,
                    null,
                    null,
                    null,
                    true,
                    "ML disabled (crickbro.ml.enabled=false); serving Stage 1 deterministic historical average.",
                    DETERMINISTIC_DISCLAIMER
            );
        }

        if (registrySyncService != null && registrySyncService.isDegradedFallbackActive()) {
            return new PlayerForecastReport(
                    "OK",
                    "STAGE1_DETERMINISTIC_FALLBACK",
                    playerId,
                    format,
                    task,
                    horizon,
                    snapshot.inningsCount(),
                    snapshot.ballsCount(),
                    deterministicMean,
                    null,
                    null,
                    null,
                    true,
                    "ML registry integrity/rollback failure active; serving Stage 1 deterministic historical average.",
                    DETERMINISTIC_DISCLAIMER
            );
        }

        PlayerForecastMlOutcome outcome = mlInferenceClient.predictPlayerForecast(new PlayerForecastMlRequest(
                playerId,
                format,
                task,
                horizon,
                snapshot.inningsCount(),
                snapshot.ballsCount(),
                snapshot.careerMean(),
                snapshot.last5Mean(),
                snapshot.last10Mean(),
                snapshot.priorBallsMean(),
                snapshot.secondaryRate()
        ));

        if ("OK".equals(outcome.status()) && "ML_MODEL".equals(outcome.source()) && outcome.pointEstimate() != null) {
            if (registrySyncService != null) {
                registrySyncService.onObservedModelVersion(
                        ModelRegistrySyncService.canonicalSlotKey("player_forecast", format, task, horizon),
                        outcome.modelVersion()
                );
            }
            return new PlayerForecastReport(
                    "OK",
                    "ML_MODEL",
                    playerId,
                    format,
                    task,
                    horizon,
                    snapshot.inningsCount(),
                    snapshot.ballsCount(),
                    round4(outcome.pointEstimate()),
                    outcome.intervalLow() != null ? round4(outcome.intervalLow()) : null,
                    outcome.intervalHigh() != null ? round4(outcome.intervalHigh()) : null,
                    outcome.modelVersion(),
                    false,
                    outcome.reason(),
                    outcome.disclaimer() != null ? outcome.disclaimer() : ML_DISCLAIMER
            );
        }

        if ("INSUFFICIENT_DATA".equals(outcome.status())) {
            return insufficientData(
                    playerId, format, task, horizon,
                    snapshot.inningsCount(), snapshot.ballsCount(),
                    outcome.reason() != null ? outcome.reason()
                            : "No promoted ML model active for " + format + " " + task + " " + horizon + "."
            );
        }

        // ML failed / unavailable / timed out -> preserve honest Stage 1 deterministic fallback for eligible player
        return new PlayerForecastReport(
                "OK",
                "STAGE1_DETERMINISTIC_FALLBACK",
                playerId,
                format,
                task,
                horizon,
                snapshot.inningsCount(),
                snapshot.ballsCount(),
                deterministicMean,
                null,
                null,
                null,
                true,
                "ML unavailable (" + (outcome.reason() != null ? outcome.reason() : "error")
                        + "); serving Stage 1 deterministic historical average.",
                DETERMINISTIC_DISCLAIMER
        );
    }

    private static String validateParameters(String playerId, String format, String task, String horizon) {
        if (playerId == null || playerId.isBlank()) {
            return "playerName / playerId is required.";
        }
        if (!SUPPORTED_FORMATS.contains(format)) {
            return "Unsupported format '" + format + "'. Expected T20, ODI, or TEST.";
        }
        if (!SUPPORTED_TASKS.contains(task)) {
            return "Unsupported task '" + task + "'. Expected BATTING or BOWLING.";
        }
        if (!SUPPORTED_HORIZONS.contains(horizon)) {
            return "Unsupported horizon '" + horizon + "'. Expected NEXT_1_MATCH or ROLLING_5_MATCH.";
        }
        return null;
    }

    private static String normalizeOrDefault(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static double computeRecentBattingMean(List<PlayerInningsScoreDto> scores, String format, double fallback) {
        if (scores == null || scores.isEmpty()) {
            return fallback;
        }
        List<Integer> matched = scores.stream()
                .filter(s -> s.format() != null && format.equalsIgnoreCase(s.format()))
                .limit(5)
                .map(PlayerInningsScoreDto::runs)
                .toList();
        if (matched.isEmpty()) {
            return fallback;
        }
        double sum = 0.0;
        for (int r : matched) {
            sum += r;
        }
        return round4(sum / matched.size());
    }

    private static PlayerForecastReport insufficientData(
            String playerId, String format, String task, String horizon,
            int innings, int balls, String reason
    ) {
        return new PlayerForecastReport(
                "INSUFFICIENT_DATA",
                "INSUFFICIENT_DATA",
                playerId,
                format,
                task,
                horizon,
                Math.max(0, innings),
                Math.max(0, balls),
                null,
                null,
                null,
                null,
                false,
                reason,
                DETERMINISTIC_DISCLAIMER
        );
    }

    private static PlayerForecastReport unavailable(
            String playerId, String format, String task, String horizon,
            int innings, int balls, String reason
    ) {
        return new PlayerForecastReport(
                "UNAVAILABLE",
                "UNAVAILABLE",
                playerId,
                format,
                task,
                horizon,
                Math.max(0, innings),
                Math.max(0, balls),
                null,
                null,
                null,
                null,
                false,
                reason,
                DETERMINISTIC_DISCLAIMER
        );
    }

    private static double round4(double v) {
        return Double.isFinite(v) ? Math.round(v * 10000.0) / 10000.0 : 0.0;
    }

    public record PlayerForecastSnapshot(
            String playerId,
            String format,
            String task,
            String horizon,
            int inningsCount,
            int ballsCount,
            double careerMean,
            double last5Mean,
            double last10Mean,
            double priorBallsMean,
            double secondaryRate
    ) {}

    public record PlayerForecastReport(
            String status,
            String source,
            String playerId,
            String format,
            String task,
            String horizon,
            int inningsCount,
            int ballsCount,
            Double pointEstimate,
            Double intervalLow,
            Double intervalHigh,
            String modelVersion,
            boolean fallbackUsed,
            String reason,
            String disclaimer
    ) {}
}
