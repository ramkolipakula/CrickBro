package com.crickbro.historical;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.MatchState;
import com.crickbro.historical.PlayerMatchupService.CompactMatchupSummary;
import com.crickbro.persistence.HistoricalTacticalEventEntity;
import com.crickbro.persistence.HistoricalTacticalEventRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.service.MatchService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class HistoricalTacticalService {

    private static final TypeReference<List<Map<String, Object>>> LIST_MAP_TYPE = new TypeReference<>() {
    };

    private final HistoricalTacticalEventRepository tacticalEventRepository;
    private final MatchRepository matchRepository;
    private final MatchService matchService;
    private final CricketDataCacheService cacheService;
    private final PlayerMatchupService playerMatchupService;
    private final ObjectMapper objectMapper;

    public HistoricalTacticalService(
            HistoricalTacticalEventRepository tacticalEventRepository,
            MatchRepository matchRepository,
            MatchService matchService,
            CricketDataCacheService cacheService,
            PlayerMatchupService playerMatchupService,
            ObjectMapper objectMapper
    ) {
        this.tacticalEventRepository = tacticalEventRepository;
        this.matchRepository = matchRepository;
        this.matchService = matchService;
        this.cacheService = cacheService;
        this.playerMatchupService = playerMatchupService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public TacticalPrecedentsResponse findPrecedentsForLocalMatch(UUID matchId) {
        MatchState state = matchService.reconstructState(matchId);
        InningsState inn = state.currentInnings();
        Double oversRemaining = null;
        if (state.oversPerInnings() != null) {
            int remBalls = Math.max(0, state.oversPerInnings() * 6 - inn.legalBalls());
            oversRemaining = Math.round((remBalls / 6.0) * 100.0) / 100.0;
        }
        TacticalSearchRequest req = new TacticalSearchRequest(
                state.format().name(),
                inn.inningsNumber(),
                oversRemaining,
                inn.totalRuns(),
                Math.max(0, 10 - inn.wickets()),
                inn.targetRuns(),
                inn.striker(),
                inn.nonStriker(),
                null,
                null,
                8
        );
        return searchInternal(req, matchId);
    }

    @Transactional(readOnly = true)
    public TacticalPrecedentsResponse findPrecedentsForLiveMatch(String externalMatchId) {
        NormalizedMatchCentre centre = cacheService.getMatchCentre(externalMatchId, false);
        Double oversRemaining = centre.ballsRemaining() != null
                ? Math.round((centre.ballsRemaining() / 6.0) * 100.0) / 100.0
                : null;
        String striker = centre.currentBatters() != null && !centre.currentBatters().isEmpty()
                ? centre.currentBatters().get(0).name() : null;
        String nonStriker = centre.currentBatters() != null && centre.currentBatters().size() > 1
                ? centre.currentBatters().get(1).name() : null;
        TacticalSearchRequest req = new TacticalSearchRequest(
                centre.summary().format().name(),
                centre.currentInningsNumber() != null ? centre.currentInningsNumber() : 1,
                oversRemaining,
                centre.runs(),
                centre.wicketsRemaining() != null ? centre.wicketsRemaining() : Math.max(0, 10 - centre.wickets()),
                centre.target(),
                striker,
                nonStriker,
                null,
                null,
                8
        );
        return searchInternal(req, null);
    }

    @Transactional(readOnly = true)
    public TacticalPrecedentsResponse searchPrecedents(TacticalSearchRequest request) {
        return searchInternal(request, null);
    }

    private TacticalPrecedentsResponse searchInternal(TacticalSearchRequest req, UUID excludeMatchId) {
        String fmtFilter = (req.format() != null && !req.format().isBlank() && !"ALL".equalsIgnoreCase(req.format()))
                ? req.format().trim().toUpperCase(Locale.ROOT)
                : null;
        String compFilter = (req.competition() != null && !req.competition().isBlank())
                ? req.competition().trim().toLowerCase(Locale.ROOT) : null;
        String seasonFilter = (req.season() != null && !req.season().isBlank())
                ? req.season().trim().toLowerCase(Locale.ROOT) : null;

        UUID zeroUuid = UUID.fromString("00000000-0000-0000-0000-000000000000");
        List<HistoricalTacticalEventEntity> candidates = tacticalEventRepository.searchCanonicalCandidates(
                excludeMatchId != null, excludeMatchId != null ? excludeMatchId : zeroUuid,
                fmtFilter != null, fmtFilter != null ? fmtFilter : "",
                compFilter != null, compFilter != null ? compFilter : "",
                seasonFilter != null, seasonFilter != null ? seasonFilter : "",
                PageRequest.of(0, 400)
        );
        if (candidates.isEmpty()) {
            return new TacticalPrecedentsResponse(
                    0,
                    "No comparable canonical historical matches exist in the archive yet under the selected criteria. Import Cricsheet matches to populate historical tactical precedents.",
                    List.of(),
                    List.of(),
                    PlayerMatchupService.CRICSHEET_ATTRIBUTION
            );
        }

        Set<UUID> candidateMatchIds = candidates.stream()
                .map(HistoricalTacticalEventEntity::getMatchId)
                .collect(Collectors.toSet());
        Map<UUID, MatchEntity> eligibleMatches = matchRepository.findAllById(candidateMatchIds).stream()
                .collect(Collectors.toMap(MatchEntity::getId, m -> m, (a, b) -> a, LinkedHashMap::new));

        int limit = req.limit() != null ? Math.max(1, Math.min(20, req.limit())) : 8;
        Double targetRrr = null;
        if (req.targetRuns() != null && req.score() != null && req.oversRemaining() != null && req.oversRemaining() > 0) {
            targetRrr = Math.max(0.0, req.targetRuns() - req.score()) / req.oversRemaining();
        }

        Double finalTargetRrr = targetRrr;
        List<ScoredEvent> scored = new ArrayList<>(candidates.size());
        for (HistoricalTacticalEventEntity ev : candidates) {
            double sim = computeSimilarity(req, finalTargetRrr, ev);
            if (sim >= 35.0) {
                scored.add(new ScoredEvent(ev, sim));
            }
        }
        // If strict filter returns few events, still return top best-effort ranked precedents with lower similarity disclosed
        if (scored.isEmpty()) {
            for (HistoricalTacticalEventEntity ev : candidates) {
                scored.add(new ScoredEvent(ev, computeSimilarity(req, finalTargetRrr, ev)));
            }
        }

        scored.sort(Comparator.comparingDouble(ScoredEvent::similarity).reversed()
                .thenComparing(s -> s.event().getMatchDate(), Comparator.nullsLast(Comparator.reverseOrder())));

        List<ScoredEvent> top = scored.stream().limit(limit).toList();
        MatchFormat batchFmt = fmtFilter != null ? MatchFormat.valueOf(fmtFilter) : null;
        Map<String, CompactMatchupSummary> batchedMatchups = playerMatchupService.summarizeActivePairs(
                top.stream().map(se -> se.event().getStrikerName()).filter(n -> n != null && !n.isBlank()).distinct().toList(),
                top.stream().map(se -> se.event().getBowlerChosen()).filter(n -> n != null && !n.isBlank()).distinct().toList(),
                batchFmt
        );
        List<TacticalPrecedentItem> precedents = new ArrayList<>(top.size());
        for (ScoredEvent se : top) {
            HistoricalTacticalEventEntity ev = se.event();
            MatchEntity match = eligibleMatches.get(ev.getMatchId());
            CompactMatchupSummary matchup = batchedMatchups.get(PlayerMatchupService.pairKey(ev.getStrikerName(), ev.getBowlerChosen()));

            precedents.add(new TacticalPrecedentItem(
                    ev.getId(),
                    ev.getMatchId(),
                    match != null ? match.getTeamA() + " vs " + match.getTeamB() : ev.getBattingTeam() + " vs " + ev.getBowlingTeam(),
                    ev.getMatchDate(),
                    ev.getFormat(),
                    ev.getCompetition(),
                    ev.getSeason(),
                    ev.getInningsNumber(),
                    ev.getOverNumber(),
                    ev.getBattingTeam(),
                    ev.getBowlingTeam(),
                    formatSituationSummary(ev),
                    ev.getMatchPhase(),
                    ev.getDecisionCategory(),
                    ev.getBowlerChosen(),
                    ev.getBowlerOversPrior(),
                    ev.getBowlerEconomyPrior(),
                    ev.getStrikerName(),
                    ev.getNonStrikerName(),
                    parseJsonList(ev.getAvailableBowlersJson()),
                    parseJsonList(ev.getSubsequentAllocationJson()),
                    matchup,
                    ev.getPreWindowSummary(),
                    ev.getOverRunsConceded(),
                    ev.getOverWicketsTaken(),
                    ev.getPostWindowRuns(),
                    ev.getPostWindowWickets(),
                    ev.getChasingWon(),
                    ev.getFinalResult(),
                    ev.getEvidenceSummary(),
                    ev.getMissingDataNotes(),
                    ev.getConfidence(),
                    Math.round(se.similarity() * 10.0) / 10.0
            ));
        }

        List<DecisionPatternSummary> patterns = summarizePatterns(top.stream().map(ScoredEvent::event).toList());
        String observation = buildAggregateObservation(top.size(), candidates.size(), patterns, fmtFilter);

        return new TacticalPrecedentsResponse(
                candidates.size(),
                observation,
                patterns,
                precedents,
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private double computeSimilarity(TacticalSearchRequest req, Double queryRrr, HistoricalTacticalEventEntity ev) {
        double score = 100.0;
        if (req.inningsNumber() != null && req.inningsNumber() != ev.getInningsNumber()) {
            // Chasing vs setting differs tactically
            boolean qChase = req.targetRuns() != null || req.inningsNumber() == 2 || req.inningsNumber() == 4;
            boolean eChase = ev.getTargetRuns() != null || ev.getInningsNumber() == 2 || ev.getInningsNumber() == 4;
            score -= (qChase == eChase) ? 10.0 : 28.0;
        }
        if (req.oversRemaining() != null && ev.getOversRemaining() != null) {
            double maxScale = "ODI".equalsIgnoreCase(ev.getFormat()) ? 50.0 : 20.0;
            double diff = Math.abs(req.oversRemaining() - ev.getOversRemaining());
            score -= Math.min(35.0, (diff / Math.max(1.0, maxScale * 0.25)) * 20.0);
        }
        if (req.wicketsRemaining() != null) {
            int evWktsRem = Math.max(0, 10 - ev.getPreWickets());
            score -= Math.min(20.0, Math.abs(req.wicketsRemaining() - evWktsRem) * 3.5);
        }
        if (req.score() != null) {
            double runScale = "ODI".equalsIgnoreCase(ev.getFormat()) ? 120.0 : ("TEST".equalsIgnoreCase(ev.getFormat()) ? 150.0 : 60.0);
            score -= Math.min(15.0, (Math.abs(req.score() - ev.getPreRuns()) / runScale) * 15.0);
        }
        if (queryRrr != null && ev.getRequiredRunRate() != null) {
            score -= Math.min(18.0, Math.abs(queryRrr - ev.getRequiredRunRate()) * 2.5);
        }
        return Math.max(0.0, score);
    }

    private List<DecisionPatternSummary> summarizePatterns(List<HistoricalTacticalEventEntity> events) {
        Map<String, List<HistoricalTacticalEventEntity>> grouped = events.stream()
                .collect(Collectors.groupingBy(HistoricalTacticalEventEntity::getDecisionCategory, LinkedHashMap::new, Collectors.toList()));
        int total = Math.max(1, events.size());
        return grouped.entrySet().stream()
                .map(e -> {
                    List<HistoricalTacticalEventEntity> rows = e.getValue();
                    double avgRuns = rows.stream().mapToInt(HistoricalTacticalEventEntity::getOverRunsConceded).average().orElse(0.0);
                    double avgWkts = rows.stream().mapToInt(HistoricalTacticalEventEntity::getOverWicketsTaken).average().orElse(0.0);
                    List<HistoricalTacticalEventEntity> chaseKnown = rows.stream().filter(r -> r.getChasingWon() != null).toList();
                    Double chasingWinRate = chaseKnown.isEmpty() ? null
                            : Math.round((chaseKnown.stream().filter(r -> Boolean.TRUE.equals(r.getChasingWon())).count() * 1000.0) / chaseKnown.size()) / 10.0;
                    return new DecisionPatternSummary(
                            e.getKey(),
                            humanizeCategory(e.getKey()),
                            rows.size(),
                            Math.round((rows.size() * 1000.0) / total) / 10.0,
                            Math.round(avgRuns * 100.0) / 100.0,
                            Math.round(avgWkts * 100.0) / 100.0,
                            chasingWinRate
                    );
                })
                .sorted(Comparator.comparingInt(DecisionPatternSummary::count).reversed())
                .toList();
    }

    private String buildAggregateObservation(
            int sampleSize,
            int evaluatedPool,
            List<DecisionPatternSummary> patterns,
            String formatFilter
    ) {
        if (sampleSize == 0 || patterns.isEmpty()) {
            return "No comparable historical overs found in the canonical archive.";
        }
        DecisionPatternSummary top = patterns.get(0);
        String fmtLabel = formatFilter != null ? formatFilter : "archived";
        return String.format(
                Locale.US,
                "Across %d comparable %s over snapshot(s) (out of %d evaluated), teams most frequently used %s (%.1f%% of cases, averaging %.2f runs and %.2f wickets in the over). Historical ball-by-ball archives observe outcomes only and never document private captaincy intent.",
                sampleSize,
                fmtLabel,
                evaluatedPool,
                top.label(),
                top.sharePercent(),
                top.avgOverRunsConceded(),
                top.avgOverWicketsTaken()
        );
    }

    private String formatSituationSummary(HistoricalTacticalEventEntity ev) {
        StringBuilder sb = new StringBuilder();
        sb.append("Inn ").append(ev.getInningsNumber())
                .append(" • Over ").append(ev.getOverNumber())
                .append(" • Pre: ").append(ev.getPreRuns()).append('/').append(ev.getPreWickets());
        if (ev.getTargetRuns() != null && ev.getRunsRequired() != null) {
            sb.append(" (need ").append(ev.getRunsRequired());
            if (ev.getOversRemaining() != null) {
                sb.append(" in ").append(String.format(Locale.US, "%.1f", ev.getOversRemaining())).append(" ov");
            }
            sb.append(')');
        }
        return sb.toString();
    }

    private String humanizeCategory(String category) {
        if (category == null) return "Bowling rotation";
        if (TacticalConstants.DecisionCategory.DEATH_BOWLER_DEPLOYED.name().equals(category)) {
            return "Primary strike / death bowler deployment";
        }
        if (TacticalConstants.DecisionCategory.PART_TIME_OR_DEPTH_BOWLER.name().equals(category)) {
            return "Additional bowling option (5th/6th/part-time candidate)";
        }
        if (TacticalConstants.DecisionCategory.WICKET_PRESERVATION_CONSOLIDATION.name().equals(category)) {
            return "Wicket-preservation & middle-overs consolidation";
        }
        if (TacticalConstants.DecisionCategory.BATTING_ACCELERATION.name().equals(category)) {
            return "High-tempo batting acceleration phase";
        }
        if (TacticalConstants.DecisionCategory.BOWLER_ROTATION_CHANGE.name().equals(category)) {
            return "New / change bowler introduced";
        }
        if (TacticalConstants.DecisionCategory.SPELL_CONTINUATION.name().equals(category)) {
            return "Established spell continuation";
        }
        return category.replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    private List<Map<String, Object>> parseJsonList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, LIST_MAP_TYPE);
        } catch (Exception e) {
            return List.of();
        }
    }

    private record ScoredEvent(HistoricalTacticalEventEntity event, double similarity) {
    }

    public record TacticalSearchRequest(
            @Size(max = 24) String format,
            @Min(1) @Max(4) Integer inningsNumber,
            @DecimalMin("0.0") @DecimalMax("90.0") Double oversRemaining,
            @Min(0) @Max(1200) Integer score,
            @Min(0) @Max(10) Integer wicketsRemaining,
            @Min(1) @Max(1200) Integer targetRuns,
            @Size(max = 120) String striker,
            @Size(max = 120) String nonStriker,
            @Size(max = 160) String competition,
            @Size(max = 32) String season,
            @Min(1) @Max(50) Integer limit
    ) {
    }

    public record DecisionPatternSummary(
            String category,
            String label,
            int count,
            double sharePercent,
            double avgOverRunsConceded,
            double avgOverWicketsTaken,
            Double chasingWinPercent
    ) {
    }

    public record TacticalPrecedentItem(
            UUID eventId,
            UUID matchId,
            String matchTitle,
            LocalDate matchDate,
            String format,
            String competition,
            String season,
            int inningsNumber,
            int overNumber,
            String battingTeam,
            String bowlingTeam,
            String situationSummary,
            String matchPhase,
            String decisionCategory,
            String bowlerChosen,
            double bowlerOversPrior,
            Double bowlerEconomyPrior,
            String strikerName,
            String nonStrikerName,
            List<Map<String, Object>> availableBowlers,
            List<Map<String, Object>> subsequentAllocation,
            CompactMatchupSummary batterMatchup,
            String preWindowSummary,
            int overRunsConceded,
            int overWicketsTaken,
            int postWindowRuns,
            int postWindowWickets,
            Boolean chasingWon,
            String finalResult,
            String evidenceSummary,
            String missingDataNotes,
            String confidence,
            double similarityScore
    ) {
    }

    public record TacticalPrecedentsResponse(
            int evaluatedEventsCount,
            String aggregateObservation,
            List<DecisionPatternSummary> decisionPatterns,
            List<TacticalPrecedentItem> precedents,
            String attribution
    ) {
    }
}
