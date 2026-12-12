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
import java.util.Collection;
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
        List<String> formats = matchRepository.findDistinctCanonicalPublicFormats();
        List<String> competitions = matchRepository.findDistinctCanonicalPublicCompetitions();
        List<String> seasons = matchRepository.findDistinctCanonicalPublicSeasons();
        List<String> teams = matchRepository.findDistinctCanonicalPublicTeams();
        List<String> venues = matchRepository.findDistinctCanonicalPublicVenues();
        Object[] summary = firstRow(matchRepository.summarizeCanonicalPublicFacetStats());

        int totalMatches = summary != null && summary[0] != null ? ((Number) summary[0]).intValue() : 0;
        LocalDate earliest = toLocalDate(summary != null ? summary[1] : null);
        LocalDate latest = toLocalDate(summary != null ? summary[2] : null);

        return new ArchiveFacets(
                List.copyOf(formats),
                List.copyOf(competitions),
                List.copyOf(seasons),
                List.copyOf(teams),
                List.copyOf(venues),
                totalMatches,
                playerRepository.count(),
                earliest,
                latest,
                CRICSHEET_ATTRIBUTION
        );
    }

    private static LocalDate toLocalDate(Object val) {
        if (val instanceof LocalDate ld) {
            return ld;
        }
        if (val instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return null;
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
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate must not be after toDate");
        }

        ResolutionResult batterRes = playerDirectoryService.resolvePlayer(batterQuery);
        ResolutionResult bowlerRes = playerDirectoryService.resolvePlayer(bowlerQuery);

        MatchFormat fmt = parseFormatFilter(formatFilter);
        String comp = competitionFilter != null && !competitionFilter.isBlank() ? competitionFilter.trim().toLowerCase(Locale.ROOT) : null;
        String seas = seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim().toLowerCase(Locale.ROOT) : null;

        long totalArchivedMatches = matchRepository.countCanonicalNonManual();
        Object[] scopeSummary = firstRow(matchRepository.summarizeCanonicalNonManualScope(
                fmt != null, fmt != null ? fmt : MatchFormat.T20,
                comp != null, comp != null ? comp : "",
                seas != null, seas != null ? seas : "",
                fromDate != null, fromDate != null ? fromDate : LocalDate.EPOCH,
                toDate != null, toDate != null ? toDate : LocalDate.EPOCH
        ));
        int filteredMatchesCount = scopeSummary != null && scopeSummary[0] != null ? ((Number) scopeSummary[0]).intValue() : 0;
        LocalDate covEarliest = scopeSummary != null ? (LocalDate) scopeSummary[1] : null;
        LocalDate covLatest = scopeSummary != null ? (LocalDate) scopeSummary[2] : null;

        Set<String> batterNorms = collectNormalizedTargets(batterQuery, batterRes);
        Set<String> bowlerNorms = collectNormalizedTargets(bowlerQuery, bowlerRes);
        Set<String> batterLowerNames = collectLowerTargets(batterQuery, batterRes);
        Set<String> bowlerLowerNames = collectLowerTargets(bowlerQuery, bowlerRes);
        UUID batterId = batterRes.resolved() != null ? batterRes.resolved().playerId() : null;
        UUID bowlerId = bowlerRes.resolved() != null ? bowlerRes.resolved().playerId() : null;

        boolean ambiguousBatter = batterId == null && !batterRes.ambiguousCandidates().isEmpty();
        boolean ambiguousBowler = bowlerId == null && !bowlerRes.ambiguousCandidates().isEmpty();

        UUID zeroUuid = UUID.fromString("00000000-0000-0000-0000-000000000000");
        List<Object[]> rawRows = (filteredMatchesCount > 0 && !ambiguousBatter && !ambiguousBowler)
                ? matchupStatRepository.findCanonicalMatchupsFiltered(
                        fmt != null, fmt != null ? fmt : MatchFormat.T20,
                        comp != null, comp != null ? comp : "",
                        seas != null, seas != null ? seas : "",
                        fromDate != null, fromDate != null ? fromDate : LocalDate.EPOCH,
                        toDate != null, toDate != null ? toDate : LocalDate.EPOCH,
                        batterId != null, batterId != null ? batterId : zeroUuid, batterLowerNames,
                        bowlerId != null, bowlerId != null ? bowlerId : zeroUuid, bowlerLowerNames
                )
                : List.of();

        Totals acc = new Totals();
        Map<MatchFormat, Totals> byFormat = new LinkedHashMap<>();
        Map<UUID, MatchPairAcc> byMatch = new LinkedHashMap<>();

        for (Object[] pair : rawRows) {
            PlayerMatchupStatEntity row = (PlayerMatchupStatEntity) pair[0];
            MatchEntity match = (MatchEntity) pair[1];
            if (match == null) continue;
            if (!matchesPlayer(row.getBatterPlayerId(), row.getBatterName(), batterId, batterNorms)) continue;
            if (!matchesPlayer(row.getBowlerPlayerId(), row.getBowlerName(), bowlerId, bowlerNorms)) continue;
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

        DatasetCoverage coverage = new DatasetCoverage(
                (int) totalArchivedMatches,
                filteredMatchesCount,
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
        return summarizeActivePair(batterName, bowlerName, format, null);
    }

    @Transactional(readOnly = true)
    public Optional<CompactMatchupSummary> summarizeActivePair(
            String batterName,
            String bowlerName,
            MatchFormat format,
            String seasonFilter
    ) {
        if (batterName == null || batterName.isBlank() || bowlerName == null || bowlerName.isBlank()) {
            return Optional.empty();
        }
        String cleanSeason = (seasonFilter != null && !seasonFilter.isBlank() && !"ALL".equalsIgnoreCase(seasonFilter.trim()))
                ? seasonFilter.trim()
                : null;
        try {
            PlayerMatchupReport report = analyzeMatchup(
                    batterName,
                    bowlerName,
                    format != null ? format.name() : null,
                    null, cleanSeason, null, null
            );
            if (!report.hasHistoricalData() && format != null && cleanSeason == null) {
                // Fall back to cross-format archive only when no season filter is active, flagging scope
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
            String scopeLabel;
            if (cleanSeason != null && format != null) {
                scopeLabel = format.name() + " · " + cleanSeason + " archive";
            } else if (cleanSeason != null) {
                scopeLabel = cleanSeason + " archive";
            } else if (format != null) {
                scopeLabel = format.name() + " archive";
            } else {
                scopeLabel = "All archived formats";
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
                    scopeLabel
            ));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /**
     * Batch-loads historical matchup summaries for a pool of batters and bowlers in O(1) SQL queries,
     * eliminating nested per-pair calls inside BowlingAllocationPredictor, KeyOverAnalyzer, and HistoricalTacticalService.
     */
    @Transactional(readOnly = true)
    public Map<String, CompactMatchupSummary> summarizeActivePairs(
            Collection<String> batterNames,
            Collection<String> bowlerNames,
            MatchFormat format
    ) {
        if (batterNames == null || batterNames.isEmpty() || bowlerNames == null || bowlerNames.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, ResolutionResult> batterResolutions = new LinkedHashMap<>();
            Map<String, Set<String>> batterNormsByInput = new LinkedHashMap<>();
            Map<String, UUID> batterIdByInput = new LinkedHashMap<>();
            Set<UUID> allBatterIds = new LinkedHashSet<>();
            Set<String> allBatterLowers = new LinkedHashSet<>();

            for (String raw : batterNames) {
                if (raw == null || raw.isBlank()) continue;
                String key = raw.trim();
                ResolutionResult res = playerDirectoryService.resolvePlayer(key);
                batterResolutions.put(key, res);
                batterNormsByInput.put(key, collectNormalizedTargets(key, res));
                UUID pid = res.resolved() != null ? res.resolved().playerId() : null;
                if (pid != null) {
                    batterIdByInput.put(key, pid);
                    allBatterIds.add(pid);
                }
                allBatterLowers.addAll(collectLowerTargets(key, res));
            }

            Map<String, ResolutionResult> bowlerResolutions = new LinkedHashMap<>();
            Map<String, Set<String>> bowlerNormsByInput = new LinkedHashMap<>();
            Map<String, UUID> bowlerIdByInput = new LinkedHashMap<>();
            Set<UUID> allBowlerIds = new LinkedHashSet<>();
            Set<String> allBowlerLowers = new LinkedHashSet<>();

            for (String raw : bowlerNames) {
                if (raw == null || raw.isBlank()) continue;
                String key = raw.trim();
                ResolutionResult res = playerDirectoryService.resolvePlayer(key);
                bowlerResolutions.put(key, res);
                bowlerNormsByInput.put(key, collectNormalizedTargets(key, res));
                UUID pid = res.resolved() != null ? res.resolved().playerId() : null;
                if (pid != null) {
                    bowlerIdByInput.put(key, pid);
                    allBowlerIds.add(pid);
                }
                allBowlerLowers.addAll(collectLowerTargets(key, res));
            }

            if (allBatterLowers.isEmpty()) allBatterLowers.add("__none__");
            if (allBowlerLowers.isEmpty()) allBowlerLowers.add("__none__");
            if (allBatterIds.isEmpty()) allBatterIds.add(UUID.fromString("00000000-0000-0000-0000-000000000000"));
            if (allBowlerIds.isEmpty()) allBowlerIds.add(UUID.fromString("00000000-0000-0000-0000-000000000000"));

            List<Object[]> rawRows = matchupStatRepository.findCanonicalMatchupsForPlayerPool(
                    allBatterIds, allBatterLowers, allBowlerIds, allBowlerLowers
            );

            Map<String, CompactMatchupSummary> result = new LinkedHashMap<>();
            for (String batKey : batterResolutions.keySet()) {
                ResolutionResult batRes = batterResolutions.get(batKey);
                UUID batId = batterIdByInput.get(batKey);
                if (batId == null && !batRes.ambiguousCandidates().isEmpty()) continue;
                Set<String> batNorms = batterNormsByInput.get(batKey);
                String resolvedBat = batRes.resolved() != null ? batRes.resolved().displayName() : batKey;

                for (String bowlKey : bowlerResolutions.keySet()) {
                    ResolutionResult bowlRes = bowlerResolutions.get(bowlKey);
                    UUID bowlId = bowlerIdByInput.get(bowlKey);
                    if (bowlId == null && !bowlRes.ambiguousCandidates().isEmpty()) continue;
                    Set<String> bowlNorms = bowlerNormsByInput.get(bowlKey);
                    String resolvedBowl = bowlRes.resolved() != null ? bowlRes.resolved().displayName() : bowlKey;

                    Totals fmtAcc = new Totals();
                    Totals allAcc = new Totals();
                    for (Object[] pair : rawRows) {
                        PlayerMatchupStatEntity row = (PlayerMatchupStatEntity) pair[0];
                        MatchEntity match = (MatchEntity) pair[1];
                        if (match == null) continue;
                        if (!matchesPlayer(row.getBatterPlayerId(), row.getBatterName(), batId, batNorms)) continue;
                        if (!matchesPlayer(row.getBowlerPlayerId(), row.getBowlerName(), bowlId, bowlNorms)) continue;
                        Map<String, Integer> kinds = parseDismissalKinds(row.getDismissalTypesJson());
                        allAcc.add(row, kinds);
                        if (format == null || match.getFormat() == format) {
                            fmtAcc.add(row, kinds);
                        }
                    }

                    boolean hasFmt = fmtAcc.ballsFaced > 0 || fmtAcc.legalBalls > 0 || fmtAcc.dismissals > 0 || fmtAcc.nonBowlerDismissals > 0;
                    boolean hasAll = allAcc.ballsFaced > 0 || allAcc.legalBalls > 0 || allAcc.dismissals > 0 || allAcc.nonBowlerDismissals > 0;
                    Totals chosen = hasFmt ? fmtAcc : allAcc;
                    boolean hasData = hasFmt || hasAll;
                    String scope = !hasData
                            ? (format != null ? format.name() + " archive" : "All archived formats")
                            : (hasFmt
                                ? (format != null ? format.name() + " archive" : "All archived formats")
                                : "All archived formats (no sample in " + format.name() + ")");

                    result.put(pairKey(batKey, bowlKey), new CompactMatchupSummary(
                            resolvedBat,
                            resolvedBowl,
                            hasData,
                            hasData && chosen.dismissals == 0,
                            chosen.batterRuns,
                            chosen.ballsFaced,
                            chosen.legalBalls,
                            round2(chosen.strikeRate()),
                            round2(chosen.dotBallPercentage()),
                            chosen.dismissals,
                            chosen.fours,
                            chosen.sixes,
                            scope
                    ));
                }
            }
            return result;
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    public static String pairKey(String batterName, String bowlerName) {
        return (batterName == null ? "" : batterName.trim().toLowerCase(Locale.ROOT))
                + "|" + (bowlerName == null ? "" : bowlerName.trim().toLowerCase(Locale.ROOT));
    }

    private static Object[] firstRow(List<Object[]> rows) {
        return (rows == null || rows.isEmpty()) ? null : rows.get(0);
    }

    private MatchFormat parseFormatFilter(String formatFilter) {
        if (formatFilter == null || formatFilter.isBlank() || "ALL".equalsIgnoreCase(formatFilter.trim())) {
            return null;
        }
        return MatchFormat.valueOf(formatFilter.trim().toUpperCase(Locale.ROOT));
    }

    private Set<String> collectLowerTargets(String rawQuery, ResolutionResult res) {
        Set<String> set = new LinkedHashSet<>();
        set.add(rawQuery.trim().toLowerCase(Locale.ROOT));
        set.add(PlayerDirectoryService.normalizeName(rawQuery));
        if (res.matchedNames() != null) {
            for (String n : res.matchedNames()) {
                if (n != null && !n.isBlank()) {
                    set.add(n.trim().toLowerCase(Locale.ROOT));
                    set.add(PlayerDirectoryService.normalizeName(n));
                }
            }
        }
        if (res.resolved() != null) {
            set.add(res.resolved().canonicalName().trim().toLowerCase(Locale.ROOT));
            set.add(res.resolved().displayName().trim().toLowerCase(Locale.ROOT));
            set.add(PlayerDirectoryService.normalizeName(res.resolved().canonicalName()));
            for (PlayerAliasEntity alias : playerAliasRepository.findByPlayerId(res.resolved().playerId())) {
                if (alias.getAliasName() != null) set.add(alias.getAliasName().trim().toLowerCase(Locale.ROOT));
                if (alias.getNormalizedAlias() != null) set.add(alias.getNormalizedAlias());
            }
        }
        if (set.isEmpty()) set.add("__none__");
        return set;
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
            List<String> teams,
            List<String> venues,
            int totalCanonicalMatches,
            long playersCount,
            LocalDate earliestDate,
            LocalDate latestDate,
            String attribution
    ) {
        public ArchiveFacets(
                List<String> formats,
                List<String> competitions,
                List<String> seasons,
                int totalCanonicalMatches,
                long playersCount,
                LocalDate earliestDate,
                LocalDate latestDate,
                String attribution
        ) {
            this(formats, competitions, seasons, List.of(), List.of(), totalCanonicalMatches, playersCount, earliestDate, latestDate, attribution);
        }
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
