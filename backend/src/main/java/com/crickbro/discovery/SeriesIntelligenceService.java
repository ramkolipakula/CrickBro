package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.discovery.SeriesStandingsCalculator.SeriesInningsInput;
import com.crickbro.discovery.SeriesStandingsCalculator.SeriesMatchInput;
import com.crickbro.discovery.SeriesStandingsCalculator.StandingsCalculationResult;
import com.crickbro.discovery.SeriesStandingsCalculator.TeamStandingRow;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.service.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class SeriesIntelligenceService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final NamedParameterJdbcTemplate namedJdbc;

    public SeriesIntelligenceService(JdbcTemplate jdbcTemplate) {
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Transactional(readOnly = true)
    public Page<SeriesSummaryDto> listSeries(
            String rawQuery,
            String rawFormat,
            String rawSeason,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        String queryLower = normalizeLower(rawQuery);
        MatchFormat formatEnum = parseOptionalFormat(rawFormat);
        String seasonLower = normalizeLower(rawSeason);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("hasQuery", queryLower != null)
                .addValue("queryLike", queryLower != null ? "%" + queryLower + "%" : "")
                .addValue("hasFormat", formatEnum != null)
                .addValue("format", formatEnum != null ? formatEnum.name() : "")
                .addValue("hasSeason", seasonLower != null)
                .addValue("season", seasonLower != null ? seasonLower : "")
                .addValue("limit", safeSize)
                .addValue("offset", safePage * safeSize);

        String baseGroupCte = """
                WITH scoped_series AS (
                    SELECT
                        MIN(m.competition_id::text)::uuid AS competition_id,
                        MIN(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) AS comp_name,
                        LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) AS comp_norm,
                        MIN(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) AS season_label,
                        LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) AS season_norm,
                        CASE WHEN COUNT(DISTINCT m.format) = 1 THEN MIN(m.format) ELSE 'MIXED' END AS format_label,
                        COUNT(*) AS matches_count,
                        SUM(CASE WHEN m.outcome_type <> 'IN_PROGRESS' THEN 1 ELSE 0 END) AS completed_count,
                        MIN(m.match_date) AS earliest_date,
                        MAX(m.match_date) AS latest_date
                    FROM matches m
                    LEFT JOIN competitions c ON m.competition_id = c.id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), '')) IS NOT NULL
                      AND (:hasFormat = FALSE OR m.format = :format)
                      AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                      AND (:hasQuery = FALSE OR (
                            LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) LIKE :queryLike
                         OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) LIKE :queryLike
                      ))
                    GROUP BY
                        LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))),
                        LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), ''))
                )
                """;

        Long totalObj = namedJdbc.queryForObject(baseGroupCte + "SELECT COUNT(*) FROM scoped_series", params, Long.class);
        long total = totalObj != null ? totalObj : 0L;
        if (total == 0L) {
            return new PageImpl<>(List.of(), PageRequest.of(safePage, safeSize), 0L);
        }

        String pageSql = baseGroupCte + """
                SELECT
                    competition_id,
                    comp_name,
                    comp_norm,
                    season_label,
                    season_norm,
                    format_label,
                    matches_count,
                    completed_count,
                    earliest_date,
                    latest_date
                FROM scoped_series
                ORDER BY latest_date DESC NULLS LAST, comp_name ASC, season_label DESC
                LIMIT :limit OFFSET :offset
                """;

        List<SeriesSummaryDto> content = namedJdbc.query(pageSql, params, (rs, rn) -> {
            String compName = rs.getString("comp_name");
            String compNorm = rs.getString("comp_norm");
            String seasonLabel = rs.getString("season_label");
            String seasonNorm = rs.getString("season_norm");
            String formatLabel = rs.getString("format_label");
            int matchesCount = rs.getInt("matches_count");
            int completedCount = rs.getInt("completed_count");
            UUID seriesId = deterministicSeriesId(compNorm, seasonNorm);
            UUID compId = rs.getObject("competition_id", UUID.class);
            boolean hasStandings = completedCount > 0;
            return new SeriesSummaryDto(
                    seriesId,
                    compId,
                    compName,
                    seasonLabel != null && !seasonLabel.isBlank() ? seasonLabel : null,
                    formatLabel,
                    matchesCount,
                    completedCount,
                    0,
                    toLocalDate(rs.getObject("earliest_date")),
                    toLocalDate(rs.getObject("latest_date")),
                    hasStandings,
                    "CRICSHEET_ARCHIVE"
            );
        });

        // Enrich exact distinct teamsCount in 1 batched SQL query for the returned page (zero N+1)
        List<String> compNorms = content.stream().map(s -> s.name().trim().toLowerCase(Locale.ROOT)).distinct().toList();
        Map<String, Integer> teamsCountBySeries = loadDistinctTeamsCountBatch(compNorms);

        List<SeriesSummaryDto> enriched = content.stream()
                .map(s -> {
                    String key = (s.name().trim().toLowerCase(Locale.ROOT))
                            + "|" + (s.season() != null ? s.season().trim().toLowerCase(Locale.ROOT) : "");
                    int teamsCount = teamsCountBySeries.getOrDefault(key, 0);
                    return new SeriesSummaryDto(
                            s.seriesId(), s.competitionId(), s.name(), s.season(), s.format(),
                            s.matchesCount(), s.completedMatchesCount(), teamsCount,
                            s.earliestDate(), s.latestDate(),
                            s.completedMatchesCount() > 0 && teamsCount >= 2,
                            s.dataSource()
                    );
                })
                .toList();

        return new PageImpl<>(enriched, PageRequest.of(safePage, safeSize), total);
    }

    @Transactional(readOnly = true)
    public SeriesStandingsDto getSeriesStandings(UUID seriesId, String rawSeasonFilter) {
        if (seriesId == null) {
            throw new IllegalArgumentException("seriesId is required");
        }
        String seasonFilterLower = normalizeLower(rawSeasonFilter);

        // 1. Fast O(1) lookup by competitions.id first (hitting PK / idx_matches_competition_id), then deterministic seriesId fallback
        SeriesKeyRow matched = findByCompetitionId(seriesId, seasonFilterLower);
        if (matched == null) {
            String candidatesSql = """
                    SELECT DISTINCT
                        m.competition_id,
                        COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), '')) AS comp_name,
                        LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) AS comp_norm,
                        COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '') AS season_label,
                        LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) AS season_norm
                    FROM matches m
                    LEFT JOIN competitions c ON m.competition_id = c.id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), '')) IS NOT NULL
                    ORDER BY comp_norm ASC, season_norm DESC
                    """;

            List<SeriesKeyRow> allKeys = namedJdbc.query(candidatesSql, new MapSqlParameterSource(), (rs, rn) -> new SeriesKeyRow(
                    rs.getObject("competition_id", UUID.class),
                    rs.getString("comp_name"),
                    rs.getString("comp_norm"),
                    rs.getString("season_label"),
                    rs.getString("season_norm")
            ));

            for (SeriesKeyRow row : allKeys) {
                if (deterministicSeriesId(row.compNorm(), row.seasonNorm()).equals(seriesId)) {
                    if (seasonFilterLower == null || row.seasonNorm().equals(seasonFilterLower)) {
                        matched = row;
                        break;
                    }
                }
            }
        }
        if (matched == null) {
            throw new ResourceNotFoundException("Canonical archive series not found: " + seriesId);
        }

        boolean filterBySeason = seasonFilterLower != null || !matched.seasonNorm().isEmpty()
                || deterministicSeriesId(matched.compNorm(), matched.seasonNorm()).equals(seriesId);
        String effectiveSeasonNorm = seasonFilterLower != null ? seasonFilterLower : matched.seasonNorm();

        MapSqlParameterSource matchParams = new MapSqlParameterSource()
                .addValue("compNorm", matched.compNorm())
                .addValue("filterBySeason", filterBySeason)
                .addValue("seasonNorm", effectiveSeasonNorm);

        // 2. Fetch all canonical public matches in this series (chronological ASC for accurate recentForm)
        String matchesSql = """
                SELECT
                    m.id,
                    m.team_a,
                    m.team_b,
                    m.format,
                    m.overs_per_innings,
                    m.venue,
                    m.match_date,
                    m.match_number,
                    m.outcome_type,
                    m.winner_team,
                    m.result_summary
                FROM matches m
                LEFT JOIN competitions c ON m.competition_id = c.id
                LEFT JOIN seasons s ON m.season_id = s.id
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''), '')) = :compNorm
                  AND (:filterBySeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :seasonNorm)
                ORDER BY m.match_date ASC NULLS LAST, m.created_at ASC, m.id ASC
                """;

        List<MatchRow> matchRows = namedJdbc.query(matchesSql, matchParams, (rs, rn) -> new MatchRow(
                rs.getObject("id", UUID.class),
                rs.getString("team_a"),
                rs.getString("team_b"),
                MatchFormat.valueOf(rs.getString("format")),
                rs.getObject("overs_per_innings") != null ? ((Number) rs.getObject("overs_per_innings")).intValue() : null,
                rs.getString("venue"),
                toLocalDate(rs.getObject("match_date")),
                rs.getString("match_number"),
                MatchOutcomeType.valueOf(rs.getString("outcome_type")),
                rs.getString("winner_team"),
                rs.getString("result_summary")
        ));

        if (matchRows.isEmpty()) {
            throw new ResourceNotFoundException("Canonical archive series not found: " + seriesId);
        }

        List<UUID> matchIds = matchRows.stream().map(MatchRow::matchId).toList();

        // 3. Batch-load regulation innings totals (is_super_over = FALSE) in 1 SQL query
        Map<UUID, List<SeriesInningsInput>> inningsByMatch = loadRegulationInningsBatch(matchIds);

        List<SeriesMatchInput> calcInputs = new ArrayList<>(matchRows.size());
        int completedCount = 0;
        LocalDate earliest = null;
        LocalDate latest = null;
        Map<MatchFormat, Integer> formatCounts = new LinkedHashMap<>();
        java.util.Set<String> distinctTeams = new java.util.LinkedHashSet<>();

        for (MatchRow mr : matchRows) {
            if (mr.outcomeType() != MatchOutcomeType.IN_PROGRESS) {
                completedCount++;
            }
            if (mr.matchDate() != null) {
                if (earliest == null || mr.matchDate().isBefore(earliest)) earliest = mr.matchDate();
                if (latest == null || mr.matchDate().isAfter(latest)) latest = mr.matchDate();
            }
            formatCounts.merge(mr.format(), 1, Integer::sum);
            distinctTeams.add(mr.teamA().trim().toLowerCase(Locale.ROOT));
            distinctTeams.add(mr.teamB().trim().toLowerCase(Locale.ROOT));

            calcInputs.add(new SeriesMatchInput(
                    mr.matchId(),
                    mr.teamA(),
                    mr.teamB(),
                    mr.format(),
                    mr.oversPerInnings(),
                    mr.outcomeType(),
                    mr.winnerTeam(),
                    inningsByMatch.getOrDefault(mr.matchId(), List.of()),
                    SeriesStandingsCalculator.isDlsOrRevisedMethod(mr.resultSummary())
            ));
        }

        MatchFormat dominantFormat = formatCounts.size() == 1
                ? formatCounts.keySet().iterator().next()
                : MatchFormat.OTHER;
        String formatLabel = formatCounts.size() == 1 ? dominantFormat.name() : "MIXED";

        StandingsCalculationResult calc = SeriesStandingsCalculator.calculate(dominantFormat, calcInputs);

        // 4. Load series top 5 batters and top 5 bowlers in 2 bounded LIMIT 5 queries
        List<SeriesLeaderDto> topRunScorers = loadTopRunScorers(matchIds);
        List<SeriesLeaderDto> topWicketTakers = loadTopWicketTakers(matchIds);

        List<SeriesMatchSummaryDto> fixtures = new ArrayList<>(matchRows.size());
        for (int i = matchRows.size() - 1; i >= 0; i--) {
            MatchRow mr = matchRows.get(i);
            List<SeriesInningsInput> inns = inningsByMatch.getOrDefault(mr.matchId(), List.of());
            List<String> scores = inns.stream()
                    .map(in -> in.battingTeam() + " " + in.runs() + "/" + in.wickets()
                            + " (" + formatBallsAsOvers(in.legalBalls()) + (in.declared() ? "d" : "") + ")")
                    .toList();
            fixtures.add(new SeriesMatchSummaryDto(
                    mr.matchId(),
                    mr.matchNumber(),
                    mr.matchDate(),
                    mr.format().name(),
                    mr.venue(),
                    mr.teamA(),
                    mr.teamB(),
                    mr.outcomeType().name(),
                    mr.winnerTeam(),
                    mr.resultSummary(),
                    scores
            ));
        }

        SeriesSummaryDto summary = new SeriesSummaryDto(
                deterministicSeriesId(matched.compNorm(), effectiveSeasonNorm),
                matched.competitionId(),
                matched.compName(),
                matched.seasonLabel() != null && !matched.seasonLabel().isBlank() ? matched.seasonLabel() : null,
                formatLabel,
                matchRows.size(),
                completedCount,
                distinctTeams.size(),
                earliest,
                latest,
                !calc.standings().isEmpty() && completedCount > 0,
                "CRICSHEET_ARCHIVE"
        );

        return new SeriesStandingsDto(
                summary,
                calc.standings(),
                fixtures,
                topRunScorers,
                topWicketTakers,
                calc.status(),
                calc.statusMessage(),
                calc.pointsRuleBasis(),
                calc.pointsSystemNote(),
                calc.pointsAvailable(),
                calc.nrrAvailable(),
                calc.seriesHeadline(),
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private Map<String, Integer> loadDistinctTeamsCountBatch(List<String> compNorms) {
        if (compNorms.isEmpty()) {
            return Map.of();
        }
        String sql = """
                SELECT comp_norm, season_norm, COUNT(DISTINCT team_norm) AS teams_count
                FROM (
                    SELECT
                        LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) AS comp_norm,
                        LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) AS season_norm,
                        LOWER(TRIM(m.team_a)) AS team_norm
                    FROM matches m
                    LEFT JOIN competitions c ON m.competition_id = c.id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''), '')) IN (:compNorms)
                    UNION
                    SELECT
                        LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) AS comp_norm,
                        LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) AS season_norm,
                        LOWER(TRIM(m.team_b)) AS team_norm
                    FROM matches m
                    LEFT JOIN competitions c ON m.competition_id = c.id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''), '')) IN (:compNorms)
                ) t
                GROUP BY comp_norm, season_norm
                """;
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("compNorms", compNorms);
        Map<String, Integer> map = new HashMap<>();
        namedJdbc.query(sql, params, rs -> {
            String key = rs.getString("comp_norm") + "|" + rs.getString("season_norm");
            map.put(key, rs.getInt("teams_count"));
        });
        return map;
    }

    private Map<UUID, List<SeriesInningsInput>> loadRegulationInningsBatch(List<UUID> matchIds) {
        if (matchIds.isEmpty()) {
            return Map.of();
        }
        String sql = """
                SELECT
                    i.match_id,
                    i.innings_number,
                    i.batting_team,
                    i.declared,
                    i.target_runs,
                    COALESCE(SUM(be.total_runs), 0) AS total_runs,
                    COALESCE(SUM(CASE WHEN be.wicket = TRUE AND (be.dismissal_type IS NULL OR be.dismissal_type <> 'RETIRED_HURT') THEN 1 ELSE 0 END), 0) AS wickets,
                    COALESCE(SUM(CASE WHEN be.legal_delivery = TRUE THEN 1 ELSE 0 END), 0) AS legal_balls,
                    COUNT(be.id) AS ball_count
                FROM innings i
                LEFT JOIN ball_events be
                  ON be.match_id = i.match_id
                 AND be.innings_number = i.innings_number
                 AND be.is_super_over = FALSE
                WHERE i.match_id IN (:matchIds)
                  AND i.is_super_over = FALSE
                GROUP BY i.match_id, i.innings_number, i.batting_team, i.declared, i.target_runs
                ORDER BY i.match_id ASC, i.innings_number ASC
                """;
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("matchIds", matchIds);
        Map<UUID, List<SeriesInningsInput>> map = new HashMap<>();
        namedJdbc.query(sql, params, rs -> {
            UUID matchId = rs.getObject("match_id", UUID.class);
            int ballCount = rs.getInt("ball_count");
            Integer targetRuns = rs.getObject("target_runs") != null ? ((Number) rs.getObject("target_runs")).intValue() : null;
            map.computeIfAbsent(matchId, ignored -> new ArrayList<>()).add(new SeriesInningsInput(
                    rs.getInt("innings_number"),
                    rs.getString("batting_team"),
                    rs.getInt("total_runs"),
                    rs.getInt("wickets"),
                    rs.getInt("legal_balls"),
                    rs.getBoolean("declared"),
                    ballCount > 0,
                    targetRuns
            ));
        });
        return map;
    }

    private List<SeriesLeaderDto> loadTopRunScorers(List<UUID> matchIds) {
        if (matchIds.isEmpty()) {
            return List.of();
        }
        String sql = """
                SELECT
                    COALESCE(NULLIF(TRIM(MAX(p.display_name)), ''), MIN(b.batter)) AS player_name,
                    MAX(i.batting_team) AS team_name,
                    COUNT(DISTINCT b.match_id) AS matches_count,
                    SUM(b.batter_runs) AS runs,
                    SUM(CASE WHEN b.extra_type <> 'WIDE' THEN 1 ELSE 0 END) AS balls_faced
                FROM ball_events b
                JOIN innings i ON i.match_id = b.match_id AND i.innings_number = b.innings_number AND i.is_super_over = FALSE
                LEFT JOIN players p ON p.id = b.batter_player_id
                WHERE b.match_id IN (:matchIds)
                  AND b.is_super_over = FALSE
                GROUP BY COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.batter)))
                HAVING SUM(b.batter_runs) > 0 OR SUM(CASE WHEN b.extra_type <> 'WIDE' THEN 1 ELSE 0 END) > 0
                ORDER BY runs DESC, balls_faced ASC, player_name ASC, COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.batter))) ASC
                LIMIT 5
                """;
        return namedJdbc.query(sql, new MapSqlParameterSource("matchIds", matchIds), (rs, rn) -> {
            int runs = rs.getInt("runs");
            int balls = rs.getInt("balls_faced");
            double sr = balls > 0 ? Math.round((runs * 10000.0) / balls) / 100.0 : 0.0;
            return new SeriesLeaderDto(
                    rs.getString("player_name"),
                    rs.getString("team_name"),
                    rs.getInt("matches_count"),
                    runs,
                    sr,
                    "Runs"
            );
        });
    }

    private List<SeriesLeaderDto> loadTopWicketTakers(List<UUID> matchIds) {
        if (matchIds.isEmpty()) {
            return List.of();
        }
        String sql = """
                SELECT
                    COALESCE(NULLIF(TRIM(MAX(p.display_name)), ''), MIN(b.bowler)) AS player_name,
                    MAX(i.bowling_team) AS team_name,
                    COUNT(DISTINCT b.match_id) AS matches_count,
                    SUM(CASE WHEN b.wicket = TRUE AND b.dismissal_type IN ('BOWLED','CAUGHT','LBW','STUMPED','HIT_WICKET') THEN 1 ELSE 0 END) AS wickets,
                    SUM(CASE WHEN b.legal_delivery = TRUE THEN 1 ELSE 0 END) AS legal_balls,
                    SUM(
                        b.batter_runs
                        + CASE WHEN b.wides_runs > 0 THEN b.wides_runs
                               WHEN b.extra_type = 'WIDE' THEN b.extras
                               ELSE 0 END
                        + CASE WHEN b.noballs_runs > 0 THEN b.noballs_runs
                               WHEN b.extra_type = 'NO_BALL' THEN LEAST(1, b.extras)
                               ELSE 0 END
                    ) AS runs_conceded
                FROM ball_events b
                JOIN innings i ON i.match_id = b.match_id AND i.innings_number = b.innings_number AND i.is_super_over = FALSE
                LEFT JOIN players p ON p.id = b.bowler_player_id
                WHERE b.match_id IN (:matchIds)
                  AND b.is_super_over = FALSE
                GROUP BY COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.bowler)))
                HAVING SUM(CASE WHEN b.wicket = TRUE AND b.dismissal_type IN ('BOWLED','CAUGHT','LBW','STUMPED','HIT_WICKET') THEN 1 ELSE 0 END) > 0
                ORDER BY wickets DESC,
                         CASE WHEN SUM(CASE WHEN b.legal_delivery = TRUE THEN 1 ELSE 0 END) > 0
                              THEN (SUM(
                                  b.batter_runs
                                  + CASE WHEN b.wides_runs > 0 THEN b.wides_runs
                                         WHEN b.extra_type = 'WIDE' THEN b.extras
                                         ELSE 0 END
                                  + CASE WHEN b.noballs_runs > 0 THEN b.noballs_runs
                                         WHEN b.extra_type = 'NO_BALL' THEN LEAST(1, b.extras)
                                         ELSE 0 END
                              ) * 6.0) / SUM(CASE WHEN b.legal_delivery = TRUE THEN 1 ELSE 0 END)
                              ELSE 999.0 END ASC,
                         player_name ASC,
                         COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.bowler))) ASC
                LIMIT 5
                """;
        return namedJdbc.query(sql, new MapSqlParameterSource("matchIds", matchIds), (rs, rn) -> {
            int balls = rs.getInt("legal_balls");
            int runsConceded = rs.getInt("runs_conceded");
            double econ = balls > 0 ? Math.round((runsConceded * 600.0) / balls) / 100.0 : 0.0;
            return new SeriesLeaderDto(
                    rs.getString("player_name"),
                    rs.getString("team_name"),
                    rs.getInt("matches_count"),
                    rs.getInt("wickets"),
                    econ,
                    "Wickets"
            );
        });
    }

    private SeriesKeyRow findByCompetitionId(UUID competitionId, String seasonFilterLower) {
        String sql = """
                SELECT DISTINCT
                    m.competition_id,
                    COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), '')) AS comp_name,
                    LOWER(COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))) AS comp_norm,
                    COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '') AS season_label,
                    LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) AS season_norm
                FROM matches m
                JOIN competitions c ON m.competition_id = c.id
                LEFT JOIN seasons s ON m.season_id = s.id
                WHERE m.competition_id = :compId
                  AND m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                ORDER BY season_norm DESC
                LIMIT 1
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("compId", competitionId)
                .addValue("hasSeason", seasonFilterLower != null)
                .addValue("season", seasonFilterLower != null ? seasonFilterLower : "");
        List<SeriesKeyRow> rows = namedJdbc.query(sql, params, (rs, rn) -> new SeriesKeyRow(
                rs.getObject("competition_id", UUID.class),
                rs.getString("comp_name"),
                rs.getString("comp_norm"),
                rs.getString("season_label"),
                rs.getString("season_norm")
        ));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public static UUID deterministicSeriesId(String normalizedCompetition, String normalizedSeason) {
        String key = (normalizedCompetition == null ? "" : normalizedCompetition.trim().toLowerCase(Locale.ROOT))
                + "|" + (normalizedSeason == null ? "" : normalizedSeason.trim().toLowerCase(Locale.ROOT));
        return UUID.nameUUIDFromBytes(("crickbro-series:" + key).getBytes(StandardCharsets.UTF_8));
    }

    private static String normalizeLower(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static MatchFormat parseOptionalFormat(String rawFormat) {
        if (rawFormat == null || rawFormat.isBlank() || "ALL".equalsIgnoreCase(rawFormat.trim())) {
            return null;
        }
        try {
            return MatchFormat.valueOf(rawFormat.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported format filter: " + rawFormat);
        }
    }

    private static LocalDate toLocalDate(Object val) {
        if (val instanceof LocalDate ld) return ld;
        if (val instanceof java.sql.Date sqlDate) return sqlDate.toLocalDate();
        return null;
    }

    private static String formatBallsAsOvers(int balls) {
        int safe = Math.max(0, balls);
        return (safe / 6) + "." + (safe % 6);
    }

    private record SeriesKeyRow(UUID competitionId, String compName, String compNorm, String seasonLabel, String seasonNorm) {
    }

    private record MatchRow(
            UUID matchId,
            String teamA,
            String teamB,
            MatchFormat format,
            Integer oversPerInnings,
            String venue,
            LocalDate matchDate,
            String matchNumber,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            String resultSummary
    ) {
    }

    public record SeriesSummaryDto(
            UUID seriesId,
            UUID competitionId,
            String name,
            String season,
            String format,
            int matchesCount,
            int completedMatchesCount,
            int teamsCount,
            LocalDate earliestDate,
            LocalDate latestDate,
            boolean hasStandings,
            String dataSource
    ) {
    }

    public record SeriesLeaderDto(
            String playerName,
            String teamName,
            int matches,
            int primaryValue,
            double secondaryMetric,
            String metricLabel
    ) {
    }

    public record SeriesMatchSummaryDto(
            UUID matchId,
            String matchNumber,
            LocalDate matchDate,
            String format,
            String venue,
            String teamA,
            String teamB,
            String outcomeType,
            String winnerTeam,
            String resultSummary,
            List<String> inningsSummaries
    ) {
    }

    public record SeriesStandingsDto(
            SeriesSummaryDto series,
            List<TeamStandingRow> standings,
            List<SeriesMatchSummaryDto> fixtures,
            List<SeriesLeaderDto> topRunScorers,
            List<SeriesLeaderDto> topWicketTakers,
            String status,
            String statusMessage,
            String pointsRuleBasis,
            String pointsSystemNote,
            boolean pointsAvailable,
            boolean nrrAvailable,
            String seriesHeadline,
            String attribution
    ) {
    }
}
