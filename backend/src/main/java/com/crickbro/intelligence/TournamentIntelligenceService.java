package com.crickbro.intelligence;

import com.crickbro.discovery.SeriesIntelligenceService;
import com.crickbro.discovery.SeriesIntelligenceService.SeriesStandingsDto;
import com.crickbro.discovery.SeriesStandingsCalculator.TeamStandingRow;
import com.crickbro.intelligence.MlInferenceClient.CompetitionRulesMlInput;
import com.crickbro.intelligence.MlInferenceClient.RemainingFixtureMlInput;
import com.crickbro.intelligence.MlInferenceClient.TeamStandingMlInput;
import com.crickbro.intelligence.MlInferenceClient.TournamentIntelligenceMlOutcome;
import com.crickbro.intelligence.MlInferenceClient.TournamentIntelligenceMlRequest;
import com.crickbro.intelligence.MlInferenceClient.TournamentLeaderProjectionDto;
import com.crickbro.intelligence.MlInferenceClient.TournamentTeamProjectionDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Coordinates Stage 1 deterministic standings/NRR with optional, gated Stage 4
 * probabilistic qualification simulation.
 *
 * <p>When crickbro.ml.enabled=false, ML fails, or competition rules / remaining
 * fixtures are missing, current deterministic standings remain labeled
 * STAGE1_DETERMINISTIC_STANDINGS and probabilistic projections report
 * UNAVAILABLE or INSUFFICIENT_DATA.
 */
@Service
public class TournamentIntelligenceService {

    private static final String DISCLAIMER =
            "Stage 1 standings reflect completed matches only. Probabilistic qualification projections require verified competition rules, remaining fixtures, and enabled ML; expected totals are not guaranteed rankings.";

    private final SeriesIntelligenceService seriesIntelligenceService;
    private final MlInferenceClient mlInferenceClient;
    @Autowired(required = false)
    private ModelRegistrySyncService registrySyncService;

    @Autowired
    public TournamentIntelligenceService(
            SeriesIntelligenceService seriesIntelligenceService,
            MlInferenceClient mlInferenceClient
    ) {
        this.seriesIntelligenceService = seriesIntelligenceService;
        this.mlInferenceClient = mlInferenceClient;
    }

    public TournamentIntelligenceReport getTournamentIntelligence(UUID seriesId, String season) {
        if (seriesId == null) {
            return new TournamentIntelligenceReport(
                    "INSUFFICIENT_DATA",
                    "INSUFFICIENT_DATA",
                    null,
                    null,
                    null,
                    List.of(),
                    false,
                    false,
                    "NO_RULES",
                    "seriesId is required.",
                    mlInferenceClient != null && mlInferenceClient.isEnabled() ? "INSUFFICIENT_DATA" : "UNAVAILABLE",
                    mlInferenceClient != null && mlInferenceClient.isEnabled() ? "INSUFFICIENT_DATA" : "UNAVAILABLE",
                    "seriesId is required for tournament intelligence.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER,
                    null
            );
        }

        if (seriesIntelligenceService == null) {
            return new TournamentIntelligenceReport(
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    seriesId.toString(),
                    null,
                    null,
                    List.of(),
                    false,
                    false,
                    "UNAVAILABLE",
                    "SeriesIntelligenceService unavailable.",
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "Series standings service unavailable.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER
            );
        }

        SeriesStandingsDto dto = seriesIntelligenceService.getSeriesStandings(seriesId, season);
        String seriesTitle = dto.series() != null ? dto.series().name() : null;
        String format = dto.series() != null ? dto.series().format() : null;
        List<TeamStandingRow> standings = dto.standings() != null ? dto.standings() : List.of();

        // Canonical Cricsheet archive standings do not store custom qualification slots or future fixtures.
        return evaluateTournamentIntelligence(new TournamentEvaluationInput(
                seriesId.toString(),
                seriesTitle,
                format,
                standings,
                dto.pointsAvailable(),
                dto.nrrAvailable(),
                dto.pointsRuleBasis(),
                dto.statusMessage(),
                null,
                List.of(),
                1000,
                42
        ));
    }

    public TournamentIntelligenceReport evaluateTournamentIntelligence(TournamentEvaluationInput input) {
        if (input == null) {
            return new TournamentIntelligenceReport(
                    "INSUFFICIENT_DATA",
                    "INSUFFICIENT_DATA",
                    null,
                    null,
                    null,
                    List.of(),
                    false,
                    false,
                    "NO_RULES",
                    "Tournament input is missing.",
                    "INSUFFICIENT_DATA",
                    "INSUFFICIENT_DATA",
                    "Tournament input is missing.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER
            );
        }

        List<TeamStandingRow> standings = input.standings() != null ? input.standings() : List.of();
        boolean hasStandings = !standings.isEmpty();
        String standingsSource = hasStandings ? "STAGE1_DETERMINISTIC_STANDINGS" : "INSUFFICIENT_DATA";

        if (mlInferenceClient == null || !mlInferenceClient.isEnabled()) {
            return new TournamentIntelligenceReport(
                    hasStandings ? "OK" : "INSUFFICIENT_DATA",
                    standingsSource,
                    input.competitionId(),
                    input.seriesName(),
                    input.format(),
                    standings,
                    input.pointsAvailable(),
                    input.nrrAvailable(),
                    input.pointsRuleBasis(),
                    input.standingsNote(),
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "Probabilistic tournament projections are unavailable because crickbro.ml.enabled=false; Stage 1 deterministic standings remain authoritative.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER,
                    null
            );
        }

        if (registrySyncService != null && registrySyncService.isDegradedFallbackActive()) {
            return new TournamentIntelligenceReport(
                    hasStandings ? "OK" : "INSUFFICIENT_DATA",
                    standingsSource,
                    input.competitionId(),
                    input.seriesName(),
                    input.format(),
                    standings,
                    input.pointsAvailable(),
                    input.nrrAvailable(),
                    input.pointsRuleBasis(),
                    input.standingsNote(),
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "ML registry integrity/rollback failure active; probabilistic projections unavailable while Stage 1 deterministic standings remain authoritative.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER,
                    null
            );
        }

        if (!hasStandings || input.rules() == null || input.fixtures() == null || input.fixtures().isEmpty()) {
            return new TournamentIntelligenceReport(
                    hasStandings ? "OK" : "INSUFFICIENT_DATA",
                    standingsSource,
                    input.competitionId(),
                    input.seriesName(),
                    input.format(),
                    standings,
                    input.pointsAvailable(),
                    input.nrrAvailable(),
                    input.pointsRuleBasis(),
                    input.standingsNote(),
                    "INSUFFICIENT_DATA",
                    "INSUFFICIENT_DATA",
                    "Probabilistic qualification projections require verified competition rules, current standings, and remaining fixtures.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER
            );
        }

        List<TeamStandingMlInput> mlStandings = standings.stream()
                .map(s -> new TeamStandingMlInput(
                        s.teamName(),
                        s.points() != null ? s.points() : 0,
                        s.won(),
                        s.runsFor(),
                        parseOversNotation(s.oversFor()),
                        s.runsAgainst(),
                        parseOversNotation(s.oversAgainst())
                ))
                .toList();

        TournamentIntelligenceMlOutcome outcome = mlInferenceClient.predictTournamentIntelligence(
                new TournamentIntelligenceMlRequest(
                        input.competitionId(),
                        input.rules(),
                        mlStandings,
                        input.fixtures(),
                        input.nSimulations(),
                        input.seed()
                )
        );

        if ("OK".equals(outcome.status()) && "ML_MODEL".equals(outcome.source())) {
            return new TournamentIntelligenceReport(
                    "OK",
                    "ML_MODEL",
                    input.competitionId(),
                    input.seriesName(),
                    input.format(),
                    standings,
                    input.pointsAvailable(),
                    input.nrrAvailable(),
                    input.pointsRuleBasis(),
                    input.standingsNote(),
                    "OK",
                    "ML_MODEL",
                    null,
                    outcome.nSimulations(),
                    outcome.seed(),
                    outcome.teams(),
                    outcome.leaderProjections(),
                    false,
                    DISCLAIMER,
                    outcome.modelVersion()
            );
        }

        if ("INSUFFICIENT_DATA".equals(outcome.status())) {
            return new TournamentIntelligenceReport(
                    hasStandings ? "OK" : "INSUFFICIENT_DATA",
                    standingsSource,
                    input.competitionId(),
                    input.seriesName(),
                    input.format(),
                    standings,
                    input.pointsAvailable(),
                    input.nrrAvailable(),
                    input.pointsRuleBasis(),
                    input.standingsNote(),
                    "INSUFFICIENT_DATA",
                    "INSUFFICIENT_DATA",
                    outcome.reason() != null ? outcome.reason()
                            : "Tournament simulation reported INSUFFICIENT_DATA.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    true,
                    DISCLAIMER
            );
        }

        return new TournamentIntelligenceReport(
                hasStandings ? "OK" : "UNAVAILABLE",
                hasStandings ? "STAGE1_DETERMINISTIC_STANDINGS" : "UNAVAILABLE",
                input.competitionId(),
                input.seriesName(),
                input.format(),
                standings,
                input.pointsAvailable(),
                input.nrrAvailable(),
                input.pointsRuleBasis(),
                input.standingsNote(),
                "UNAVAILABLE",
                "UNAVAILABLE",
                outcome.reason() != null ? outcome.reason()
                        : "Probabilistic tournament simulation is currently unavailable; showing Stage 1 deterministic standings.",
                null,
                null,
                List.of(),
                List.of(),
                true,
                DISCLAIMER
        );
    }

    private static double parseOversNotation(String rawOvers) {
        if (rawOvers == null || rawOvers.isBlank()) {
            return 0.0;
        }
        try {
            return Double.parseDouble(rawOvers.trim());
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    public record TournamentEvaluationInput(
            String competitionId,
            String seriesName,
            String format,
            List<TeamStandingRow> standings,
            boolean pointsAvailable,
            boolean nrrAvailable,
            String pointsRuleBasis,
            String standingsNote,
            CompetitionRulesMlInput rules,
            List<RemainingFixtureMlInput> fixtures,
            int nSimulations,
            int seed
    ) {}

    public record TournamentIntelligenceReport(
            String status,
            String source,
            String competitionId,
            String seriesName,
            String format,
            List<TeamStandingRow> standings,
            boolean pointsAvailable,
            boolean nrrAvailable,
            String pointsRuleBasis,
            String standingsNote,
            String probabilisticStatus,
            String probabilisticSource,
            String probabilisticReason,
            Integer nSimulations,
            Integer seed,
            List<TournamentTeamProjectionDto> qualificationProjections,
            List<TournamentLeaderProjectionDto> leaderProjections,
            boolean fallbackUsed,
            String disclaimer,
            String modelVersion
    ) {
        public TournamentIntelligenceReport(
                String status,
                String source,
                String competitionId,
                String seriesName,
                String format,
                List<TeamStandingRow> standings,
                boolean pointsAvailable,
                boolean nrrAvailable,
                String pointsRuleBasis,
                String standingsNote,
                String probabilisticStatus,
                String probabilisticSource,
                String probabilisticReason,
                Integer nSimulations,
                Integer seed,
                List<TournamentTeamProjectionDto> qualificationProjections,
                List<TournamentLeaderProjectionDto> leaderProjections,
                boolean fallbackUsed,
                String disclaimer
        ) {
            this(
                    status, source, competitionId, seriesName, format, standings,
                    pointsAvailable, nrrAvailable, pointsRuleBasis, standingsNote,
                    probabilisticStatus, probabilisticSource, probabilisticReason,
                    nSimulations, seed, qualificationProjections, leaderProjections,
                    fallbackUsed, disclaimer, null
            );
        }
    }
}
