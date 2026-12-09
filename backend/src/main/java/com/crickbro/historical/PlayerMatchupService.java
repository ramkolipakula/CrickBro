package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.historical.PlayerDirectoryService.PlayerCandidate;
import com.crickbro.historical.PlayerDirectoryService.ResolutionResult;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerAliasEntity;
import com.crickbro.persistence.PlayerAliasRepository;
import com.crickbro.persistence.PlayerMatchupStatEntity;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.crickbro.persistence.PlayerRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PlayerMatchupService {

    public static final String CRICSHEET_ATTRIBUTION = "Ball-by-ball historical data sourced from Cricsheet (https://cricsheet.org/).";

    private static final TypeReference<Map<String, Integer>> MAP_TYPE = new TypeReference<>() {
    };

    private final PlayerDirectoryService playerDirectoryService;
    private final PlayerRepository playerRepository;
    private final PlayerAliasRepository playerAliasRepository;
    private final PlayerMatchupStatRepository matchupStatRepository;
    private final MatchRepository matchRepository;
    private final ObjectMapper objectMapper;

    public PlayerMatchupService(
            PlayerDirectoryService playerDirectoryService,
            PlayerRepository playerRepository,
            PlayerAliasRepository playerAliasRepository,
            PlayerMatchupStatRepository matchupStatRepository,
            MatchRepository matchRepository,
            ObjectMapper objectMapper
    ) {
        this.playerDirectoryService = playerDirectoryService;
        this.playerRepository = playerRepository;
        this.playerAliasRepository = playerAliasRepository;
        this.matchupStatRepository = matchupStatRepository;
        this.matchRepository = matchRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ArchiveFacets getArchiveFacets() {
        List<MatchEntity> archiveMatches = loadHistoricalArchiveMatches();
        Set<String> formats = new LinkedHashSet<>();
        Set<String> competitions = new LinkedHashSet<>();
        Set<String> seasons = new LinkedHashSet<>();
        LocalDate earliest = null;
        LocalDate latest = null;

        for (MatchEntity m : archiveMatches) {
            if (m.getFormat() != null) {
                formats.add(m.getFormat().name());
            }
            if (m.getCompetition() != null && !m.getCompetition().isBlank()) {
                competitions.add(m.getCompetition().trim());
            }
            if (m.getSeason() != null && !m.getSeason().isBlank()) {
                seasons.add(m.getSeason().trim());
            }
            if (m.getMatchDate() != null) {
                if (earliest == null || m.getMatchDate().isBefore(earliest)) earliest = m.getMatchDate();
                if (latest == null || m.getMatchDate().isAfter(latest)) latest = m.getMatchDate();
            }
        }

        List<String> sortedCompetitions = competitions.stream().sorted().toList();
        List<String> sortedSeasons = seasons.stream().sorted(Comparator.reverseOrder()).toList();
        return new ArchiveFacets(
                List.copyOf(formats),
                sortedCompetitions,
                sortedSeasons,
                archiveMatches.size(),
                playerRepository.count(),
                earliest,
                latest,
                CRICSHEET_ATTRIBUTION
        );
    }

    @Transactional(readOnly = true)
    public PlayerMatchupReport analyzeMatchup(
            String batterQuery,
            String bowlerQuery,
            String formatFilter,
            String competitionFilter,
            String seasonFilter,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        if (batterQuery == null || batterQuery.isBlank() || bowlerQuery == null || bowlerQuery.isBlank()) {
            throw new IllegalArgumentException("Both batter and bowler parameters are required");
        }

        ResolutionResult batterRes = playerDirectoryService.resolvePlayer(batterQuery);
        ResolutionResult bowlerRes = playerDirectoryService.resolvePlayer(bowlerQuery);

        List<MatchEntity> allArchiveMatches = loadHistoricalArchiveMatches();
        List<MatchEntity> filteredMatches = filterMatches(allArchiveMatches, formatFilter, competitionFilter, seasonFilter, fromDate, toDate);
        Map<UUID, MatchEntity> filteredById = filteredMatches.stream()
                .collect(Collectors.toMap(MatchEntity::getId, m -> m, (a, b) -> a, LinkedHashMap::new));

        Set<String> batterNorms = collectNormalizedTargets(batterQuery, batterRes);
        Set<String> bowlerNorms = collectNormalizedTargets(bowlerQuery, bowlerRes);
        UUID batterId = batterRes.resolved() != null ? batterRes.resolved().playerId() : null;
        UUID bowlerId = bowlerRes.resolved() != null ? bowlerRes.resolved().playerId() : null;

        boolean ambiguousBatter = batterId == null && !batterRes.ambiguousCandidates().isEmpty();
        boolean ambiguousBowler = bowlerId == null && !bowlerRes.ambiguousCandidates().isEmpty();

        List<PlayerMatchupStatEntity> matchedRows = (!filteredMatches.isEmpty() && !ambiguousBatter && !ambiguousBowler)
                ? matchupStatRepository.findByMatchIdIn(filteredById.keySet()).stream()
                .filter(row -> matchesPlayer(row.getBatterPlayerId(), row.getBatterName(), batterId, batterNorms))
                .filter(row -> matchesPlayer(row.getBowlerPlayerId(), row.getBowlerName(), bowlerId, bowlerNorms))
                .toList()
                : List.of();

        Totals acc = new Totals();
        Map<MatchFormat, Totals> byFormat = new LinkedHashMap<>();
        Map<UUID, MatchPairAcc> byMatch = new LinkedHashMap<>();

        for (PlayerMatchupStatEntity row : matchedRows) {
            MatchEntity match = filteredById.get(row.getMatchId());
            if (match == null) continue;
            Map<String, Integer> kinds = parseDismissalKinds(row.getDismissalTypesJson());

            acc.add(row, kinds);
            byFormat.computeIfAbsent(match.getFormat(), k -> new Totals()).add(row, kinds);
            byMatch.computeIfAbsent(match.getId(), k -> new MatchPairAcc(match)).add(row);
        }

        boolean hasHistoricalData = acc.ballsFaced > 0 || acc.legalBalls > 0 || acc.dismissals > 0 || acc.nonBowlerDismissals > 0;
        boolean zeroDismissalsInObservedData = hasHistoricalData && acc.dismissals == 0;

        String resolvedBatterName = batterRes.resolved() != null
                ? batterRes.resolved().displayName()
                : batterQuery.trim();
        String resolvedBowlerName = bowlerRes.resolved() != null
                ? bowlerRes.resolved().displayName()
                : bowlerQuery.trim();

        String statusMessage = buildStatusMessage(
                resolvedBatterName, resolvedBowlerName,
                ambiguousBatter, ambiguousBowler,
                hasHistoricalData, zeroDismissalsInObservedData,
                acc, byMatch.size()
        );

        List<FormatMatchupBreakdown> formatBreakdown = byFormat.entrySet().stream()
                .map(e -> new FormatMatchupBreakdown(
                        e.getKey(),
                        e.getValue().distinctMatchIds.size(),
                        e.getValue().batterRuns,
                        e.getValue().ballsFaced,
                        e.getValue().legalBalls,
                        round2(e.getValue().strikeRate()),
                        e.getValue().fours,
                        e.getValue().sixes,
                        e.getValue().dismissals,
                        e.getValue().nonBowlerDismissals,
                        e.getValue().dotBalls,
                        round2(e.getValue().dotBallPercentage()),
                        e.getValue().averageRunsPerDismissal()
                ))
                .toList();

        List<MatchupAppearanceSummary> matchHistory = byMatch.values().stream()
                .sorted(Comparator.comparing((MatchPairAcc m) -> m.match.getMatchDate(),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(12)
                .map(m -> new MatchupAppearanceSummary(
                        m.match.getId(),
                        m.match.getMatchDate(),
                        m.match.getFormat(),
                        m.match.getCompetition(),
                        m.match.getSeason(),
                        m.match.getTeamA() + " vs " + m.match.getTeamB(),
                        m.runs,
                        m.ballsFaced,
                        m.legalBalls,
                        m.fours,
                        m.sixes,
                        m.dismissals
                ))
                .toList();

        LocalDate covEarliest = null;
        LocalDate covLatest = null;
        for (MatchEntity m : filteredMatches) {
            if (m.getMatchDate() != null) {
                if (covEarliest == null || m.getMatchDate().isBefore(covEarliest)) covEarliest = m.getMatchDate();
                if (covLatest == null || m.getMatchDate().isAfter(covLatest)) covLatest = m.getMatchDate();
            }
        }

        DatasetCoverage coverage = new DatasetCoverage(
                allArchiveMatches.size(),
                filteredMatches.size(),
                byMatch.size(),
                covEarliest,
                covLatest,
                describeFilters(formatFilter, competitionFilter, seasonFilter, fromDate, toDate),
                CRICSHEET_ATTRIBUTION
        );

        return new PlayerMatchupReport(
                batterQuery.trim(),
                bowlerQuery.trim(),
                resolvedBatterName,
                resolvedBowlerName,
                batterRes.resolved() != null ? batterRes.resolved().cricsheetPersonId() : null,
                bowlerRes.resolved() != null ? bowlerRes.resolved().cricsheetPersonId() : null,
                batterRes.ambiguousCandidates(),
                bowlerRes.ambiguousCandidates(),
                hasHistoricalData,
                zeroDismissalsInObservedData,
                statusMessage,
                acc.batterRuns,
                acc.legalBalls,
                acc.ballsFaced,
                acc.dotBalls,
                round2(acc.strikeRate()),
                round2(acc.dotBallPercentage()),
                acc.fours,
                acc.sixes,
                acc.dismissals,
                acc.nonBowlerDismissals,
                acc.averageRunsPerDismissal(),
                Map.copyOf(acc.dismissalKinds),
                byMatch.size(),
                formatBreakdown,
                coverage,
                matchHistory
        );
    }

    /**
     * Lightweight matchup summary used by Intelligence & Tactical engines. Returns empty if pair cannot be resolved cleanly.
     */
    @Transactional(readOnly = true)
    public Optional<CompactMatchupSummary> summarizeActivePair(String batterName, String bowlerName, MatchFormat format) {
        if (batterName == null || batterName.isBlank() || bowlerName == null || bowlerName.isBlank()) {
            return Optional.empty();
        }
        try {
            PlayerMatchupReport report = analyzeMatchup(
                    batterName,
                    bowlerName,
                    format != null ? format.name() : null,
                    null, null, null, null
            );
            if (!report.hasHistoricalData() && format != null) {
                // Fall back to cross-format archive if none recorded in this exact format, flagging scope
                PlayerMatchupReport allFormats = analyzeMatchup(batterName, bowlerName, null, null, null, null, null);
                if (!allFormats.hasHistoricalData()) {
                    return Optional.of(CompactMatchupSummary.empty(report.resolvedBatterName(), report.resolvedBowlerName()));
                }
                return Optional.of(new CompactMatchupSummary(
                        allFormats.resolvedBatterName(),
                        allFormats.resolvedBowlerName(),
                        true,
                        allFormats.zeroDismissalsInObservedData(),
                        allFormats.runs(),
                        allFormats.ballsFaced(),
                        allFormats.legalBalls(),
                        allFormats.strikeRate(),
                        allFormats.dotBallPercentage(),
                        allFormats.dismissals(),
                        allFormats.fours(),
                        allFormats.sixes(),
                        "All archived formats (no sample in " + format.name() + ")"
                ));
            }
            return Optional.of(new CompactMatchupSummary(
                    report.resolvedBatterName(),
                    report.resolvedBowlerName(),
                    report.hasHistoricalData(),
                    report.zeroDismissalsInObservedData(),
                    report.runs(),
                    report.ballsFaced(),
                    report.legalBalls(),
                    report.strikeRate(),
                    report.dotBallPercentage(),
                    report.dismissals(),
                    report.fours(),
                    report.sixes(),
                    format != null ? format.name() + " archive" : "All archived formats"
            ));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private List<MatchEntity> loadHistoricalArchiveMatches() {
        return matchRepository.findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc().stream()
                .filter(m -> !"MANUAL".equalsIgnoreCase(m.getSource()))
                .toList();
    }

    private List<MatchEntity> filterMatches(
            List<MatchEntity> all,
            String formatFilter,
            String competitionFilter,
            String seasonFilter,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        MatchFormat fmt = null;
        if (formatFilter != null && !formatFilter.isBlank() && !"ALL".equalsIgnoreCase(formatFilter.trim())) {
            fmt = MatchFormat.valueOf(formatFilter.trim().toUpperCase(Locale.ROOT));
        }
        String comp = competitionFilter != null && !competitionFilter.isBlank() ? competitionFilter.trim().toLowerCase(Locale.ROOT) : null;
        String seas = seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim().toLowerCase(Locale.ROOT) : null;

        MatchFormat finalFmt = fmt;
        return all.stream()
                .filter(m -> finalFmt == null || m.getFormat() == finalFmt)
                .filter(m -> comp == null || (m.getCompetition() != null && m.getCompetition().toLowerCase(Locale.ROOT).contains(comp)))
                .filter(m -> seas == null || (m.getSeason() != null && m.getSeason().trim().equalsIgnoreCase(seas)))
                .filter(m -> fromDate == null || (m.getMatchDate() != null && !m.getMatchDate().isBefore(fromDate)))
                .filter(m -> toDate == null || (m.getMatchDate() != null && !m.getMatchDate().isAfter(toDate)))
                .toList();
    }

    private Set<String> collectNormalizedTargets(String rawQuery, ResolutionResult res) {
        Set<String> set = new HashSet<>();
        set.add(PlayerDirectoryService.normalizeName(rawQuery));
        if (res.matchedNames() != null) {
            res.matchedNames().forEach(n -> set.add(PlayerDirectoryService.normalizeName(n)));
        }
        if (res.resolved() != null) {
            set.add(PlayerDirectoryService.normalizeName(res.resolved().canonicalName()));
            for (PlayerAliasEntity alias : playerAliasRepository.findByPlayerId(res.resolved().playerId())) {
                set.add(alias.getNormalizedAlias());
            }
        }
        return set;
    }

    private boolean matchesPlayer(UUID rowPlayerId, String rowName, UUID resolvedId, Set<String> normalizedAliases) {
        if (resolvedId != null && resolvedId.equals(rowPlayerId)) {
            return true;
        }
        return normalizedAliases.contains(PlayerDirectoryService.normalizeName(rowName));
    }

    private Map<String, Integer> parseDismissalKinds(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String buildStatusMessage(
            String batter,
            String bowler,
            boolean ambiguousBatter,
            boolean ambiguousBowler,
            boolean hasData,
            boolean zeroDismissals,
            Totals acc,
            int matchesCount
    ) {
        if (ambiguousBatter || ambiguousBowler) {
            return "Multiple archived players matched your query; please select an exact player from the candidate list.";
        }
        if (!hasData) {
            return "No historical ball-by-ball data available in the archive for " + batter + " vs " + bowler + " under the active filters.";
        }
        if (zeroDismissals) {
            return "Zero bowler-credited dismissals in " + acc.ballsFaced + " balls faced (" + acc.legalBalls
                    + " legal deliveries) across " + matchesCount + " archived match(es) — distinct from missing data.";
        }
        return acc.batterRuns + " runs off " + acc.ballsFaced + " balls faced with " + acc.dismissals
                + " bowler-credited dismissal(s) across " + matchesCount + " archived match(es).";
    }

    private String describeFilters(
            String formatFilter,
            String competitionFilter,
            String seasonFilter,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        List<String> parts = new ArrayList<>();
        if (formatFilter != null && !formatFilter.isBlank() && !"ALL".equalsIgnoreCase(formatFilter)) {
            parts.add("Format: " + formatFilter.trim().toUpperCase(Locale.ROOT));
        }
        if (competitionFilter != null && !competitionFilter.isBlank()) {
            parts.add("Competition: " + competitionFilter.trim());
        }
        if (seasonFilter != null && !seasonFilter.isBlank()) {
            parts.add("Season: " + seasonFilter.trim());
        }
        if (fromDate != null || toDate != null) {
            parts.add("Dates: " + (fromDate != null ? fromDate : "start") + " to " + (toDate != null ? toDate : "present"));
        }
        return parts.isEmpty() ? "All canonical archive matches" : String.join(" | ", parts);
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static class Totals {
        int batterRuns;
        int legalBalls;
        int ballsFaced;
        int dotBalls;
        int fours;
        int sixes;
        int dismissals;
        int nonBowlerDismissals;
        final Map<String, Integer> dismissalKinds = new LinkedHashMap<>();
        final Set<UUID> distinctMatchIds = new HashSet<>();

        void add(PlayerMatchupStatEntity row, Map<String, Integer> kinds) {
            distinctMatchIds.add(row.getMatchId());
            batterRuns += row.getBatterRuns();
            legalBalls += row.getLegalBalls();
            ballsFaced += row.getBallsFaced();
            dotBalls += row.getDotBalls();
            fours += row.getFours();
            sixes += row.getSixes();
            dismissals += row.getDismissals();
            nonBowlerDismissals += row.getNonBowlerDismissals();
            kinds.forEach((k, v) -> dismissalKinds.merge(k, v, Integer::sum));
        }

        double strikeRate() {
            return ballsFaced > 0 ? (batterRuns * 100.0) / ballsFaced : 0.0;
        }

        double dotBallPercentage() {
            return ballsFaced > 0 ? (dotBalls * 100.0) / ballsFaced : 0.0;
        }

        Double averageRunsPerDismissal() {
            return dismissals > 0 ? round2((double) batterRuns / dismissals) : null;
        }
    }

    private static class MatchPairAcc {
        final MatchEntity match;
        int runs;
        int ballsFaced;
        int legalBalls;
        int fours;
        int sixes;
        int dismissals;

        MatchPairAcc(MatchEntity match) {
            this.match = match;
        }

        void add(PlayerMatchupStatEntity row) {
            runs += row.getBatterRuns();
            ballsFaced += row.getBallsFaced();
            legalBalls += row.getLegalBalls();
            fours += row.getFours();
            sixes += row.getSixes();
            dismissals += row.getDismissals();
        }
    }

    public record ArchiveFacets(
            List<String> formats,
            List<String> competitions,
            List<String> seasons,
            int totalCanonicalMatches,
            long playersCount,
            LocalDate earliestDate,
            LocalDate latestDate,
            String attribution
    ) {
    }

    public record FormatMatchupBreakdown(
            MatchFormat format,
            int matchesCount,
            int runs,
            int ballsFaced,
            int legalBalls,
            double strikeRate,
            int fours,
            int sixes,
            int dismissals,
            int nonBowlerDismissals,
            int dotBalls,
            double dotBallPercentage,
            Double averageRunsPerDismissal
    ) {
    }

    public record DatasetCoverage(
            int totalCanonicalMatches,
            int filteredMatchesEvaluated,
            int matchesWithPair,
            LocalDate earliestMatchDate,
            LocalDate latestMatchDate,
            String appliedFiltersDescription,
            String attribution
    ) {
    }

    public record MatchupAppearanceSummary(
            UUID matchId,
            LocalDate matchDate,
            MatchFormat format,
            String competition,
            String season,
            String fixture,
            int runs,
            int ballsFaced,
            int legalBalls,
            int fours,
            int sixes,
            int dismissals
    ) {
    }

    public record PlayerMatchupReport(
            String batterQuery,
            String bowlerQuery,
            String resolvedBatterName,
            String resolvedBowlerName,
            String batterCricsheetPersonId,
            String bowlerCricsheetPersonId,
            List<PlayerCandidate> ambiguousBatterCandidates,
            List<PlayerCandidate> ambiguousBowlerCandidates,
            boolean hasHistoricalData,
            boolean zeroDismissalsInObservedData,
            String statusMessage,
            int runs,
            int legalBalls,
            int ballsFaced,
            int dotBalls,
            double strikeRate,
            double dotBallPercentage,
            int fours,
            int sixes,
            int dismissals,
            int nonBowlerDismissals,
            Double averageRunsPerDismissal,
            Map<String, Integer> dismissalTypes,
            int matchesCount,
            List<FormatMatchupBreakdown> formatBreakdown,
            DatasetCoverage coverage,
            List<MatchupAppearanceSummary> matchHistory
    ) {
    }

    public record CompactMatchupSummary(
            String batterName,
            String bowlerName,
            boolean hasHistoricalData,
            boolean zeroDismissalsInObservedData,
            int runs,
            int ballsFaced,
            int legalBalls,
            double strikeRate,
            double dotBallPercentage,
            int dismissals,
            int fours,
            int sixes,
            String scopeLabel
    ) {
        public static CompactMatchupSummary empty(String batterName, String bowlerName) {
            return new CompactMatchupSummary(batterName, bowlerName, false, false, 0, 0, 0, 0.0, 0.0, 0, 0, 0, "None");
        }
    }
}
