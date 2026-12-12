package com.crickbro.discovery;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.crickbro.historical.PlayerDirectoryService;
import com.crickbro.historical.PlayerDirectoryService.PlayerCandidate;
import com.crickbro.historical.PlayerDirectoryService.ResolutionResult;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerAliasEntity;
import com.crickbro.persistence.PlayerAliasRepository;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.security.CurrentUserContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class DiscoveryService {

    private static final TypeReference<List<String>> LIST_STRING = new TypeReference<>() {
    };
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final CricketDataCacheService cacheService;
    private final MatchRepository matchRepository;
    private final PlayerDirectoryService playerDirectoryService;
    private final PlayerAliasRepository playerAliasRepository;
    private final UserPreferenceRepository preferenceRepository;
    private final UserProfileRepository userProfileRepository;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ObjectMapper objectMapper;

    public DiscoveryService(
            CricketDataCacheService cacheService,
            MatchRepository matchRepository,
            PlayerDirectoryService playerDirectoryService,
            PlayerAliasRepository playerAliasRepository,
            UserPreferenceRepository preferenceRepository,
            UserProfileRepository userProfileRepository,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper
    ) {
        this.cacheService = cacheService;
        this.matchRepository = matchRepository;
        this.playerDirectoryService = playerDirectoryService;
        this.playerAliasRepository = playerAliasRepository;
        this.preferenceRepository = preferenceRepository;
        this.userProfileRepository = userProfileRepository;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public SearchResponseDto search(String query) {
        String q = query != null ? query.trim() : "";
        String lower = q.toLowerCase(Locale.ROOT);

        LiveDashboardResponse dash = cacheService.getDashboard(false);
        List<NormalizedMatchSummary> allLive = new ArrayList<>();
        allLive.addAll(dash.liveMatches());
        allLive.addAll(dash.upcomingMatches());
        allLive.addAll(dash.recentMatches());

        List<SearchMatchHit> matchHits = new ArrayList<>();
        Set<String> teamSet = new LinkedHashSet<>();

        for (NormalizedMatchSummary m : allLive) {
            m.teams().forEach(t -> {
                if (lower.isEmpty() || t.name().toLowerCase(Locale.ROOT).contains(lower)
                        || t.shortName().toLowerCase(Locale.ROOT).contains(lower)) {
                    teamSet.add(t.name());
                }
            });
            if (lower.isEmpty()
                    || m.name().toLowerCase(Locale.ROOT).contains(lower)
                    || (m.seriesName() != null && m.seriesName().toLowerCase(Locale.ROOT).contains(lower))
                    || (m.venue() != null && m.venue().toLowerCase(Locale.ROOT).contains(lower))) {
                matchHits.add(new SearchMatchHit(m.matchId(), "LIVE", m.name(), m.format().name(), m.statusText()));
            }
        }

        Optional<UUID> currentUser = CurrentUserContext.currentUserId();
        UUID userUuid = currentUser.orElse(ZERO_UUID);
        List<MatchEntity> localMatches = lower.isEmpty()
                ? matchRepository.findVisibleMatches(currentUser.isPresent(), userUuid, PageRequest.of(0, 15)).getContent()
                : matchRepository.searchVisibleMatchesByKeyword(lower, currentUser.isPresent(), userUuid, PageRequest.of(0, 15));

        for (MatchEntity m : localMatches) {
            if (lower.isEmpty() || m.getTeamA().toLowerCase(Locale.ROOT).contains(lower)) teamSet.add(m.getTeamA());
            if (lower.isEmpty() || m.getTeamB().toLowerCase(Locale.ROOT).contains(lower)) teamSet.add(m.getTeamB());
            String title = m.getTeamA() + " vs " + m.getTeamB();
            if (lower.isEmpty()
                    || title.toLowerCase(Locale.ROOT).contains(lower)
                    || (m.getCompetition() != null && m.getCompetition().toLowerCase(Locale.ROOT).contains(lower))) {
                matchHits.add(new SearchMatchHit(
                        m.getId().toString(),
                        "LOCAL",
                        title,
                        m.getFormat().name(),
                        m.getResultSummary() != null ? m.getResultSummary() : m.getOutcomeType().name()
                ));
            }
        }

        List<PlayerCandidate> players = playerDirectoryService.searchPlayers(q).stream().limit(15).toList();
        return new SearchResponseDto(
                q,
                matchHits.stream().limit(15).toList(),
                players,
                teamSet.stream().limit(15).toList()
        );
    }

    @Transactional(readOnly = true)
    public PlayerProfileDto getPlayerProfile(String name) {
        return getPlayerProfile(name, null, null);
    }

    @Transactional(readOnly = true)
    public PlayerProfileDto getPlayerProfile(String name, String formatFilter, String seasonFilter) {
        String clean = name != null ? name.trim() : "";
        if (clean.isEmpty()) {
            return emptyPlayerProfile("", null, null, "INSUFFICIENT_DATA",
                    "Enter a player name to inspect career archive statistics.", List.of());
        }

        MatchFormat parsedFormat = parseOptionalFormat(formatFilter);
        String cleanSeason = normalizeOptionalLower(seasonFilter);

        ResolutionResult resolution = playerDirectoryService.resolvePlayer(clean);
        if (resolution.resolved() == null && resolution.ambiguousCandidates().size() > 1) {
            return emptyPlayerProfile(
                    clean,
                    parsedFormat != null ? parsedFormat.name() : null,
                    seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null,
                    "AMBIGUOUS",
                    "Multiple archived players matched '" + clean + "'. Select an exact player to avoid blending careers.",
                    resolution.ambiguousCandidates()
            );
        }

        Set<UUID> resolvedPlayerIds = new LinkedHashSet<>();
        Set<String> exactLowerNames = new LinkedHashSet<>();
        String lower = clean.toLowerCase(Locale.ROOT);
        exactLowerNames.add(lower);

        UUID resolvedPlayerId = null;
        String canonicalName = clean;
        String displayName = clean;
        String cricsheetPersonId = null;

        if (resolution.resolved() != null) {
            PlayerCandidate resolved = resolution.resolved();
            resolvedPlayerId = resolved.playerId();
            resolvedPlayerIds.add(resolvedPlayerId);
            if (resolved.canonicalName() != null && !resolved.canonicalName().isBlank()) {
                canonicalName = resolved.canonicalName().trim();
                exactLowerNames.add(canonicalName.toLowerCase(Locale.ROOT));
            }
            if (resolved.displayName() != null && !resolved.displayName().isBlank()) {
                displayName = resolved.displayName().trim();
                exactLowerNames.add(displayName.toLowerCase(Locale.ROOT));
            }
            cricsheetPersonId = resolved.cricsheetPersonId();
            for (PlayerAliasEntity alias : playerAliasRepository.findByPlayerId(resolvedPlayerId)) {
                if (alias.getAliasName() != null && !alias.getAliasName().isBlank()) {
                    exactLowerNames.add(alias.getAliasName().trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        for (String matched : resolution.matchedNames()) {
            if (matched != null && !matched.isBlank()) {
                exactLowerNames.add(matched.trim().toLowerCase(Locale.ROOT));
            }
        }
        if (exactLowerNames.isEmpty()) {
            exactLowerNames.add("__none__");
        }

        boolean hasPlayerIds = !resolvedPlayerIds.isEmpty();
        boolean allowSubstring = !hasPlayerIds;
        String substringPattern = allowSubstring ? "%" + lower + "%" : "";

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("exactLowerNames", exactLowerNames)
                .addValue("hasFormat", parsedFormat != null)
                .addValue("format", parsedFormat != null ? parsedFormat.name() : "")
                .addValue("hasSeason", cleanSeason != null)
                .addValue("season", cleanSeason != null ? cleanSeason : "");

        String bowlerRunsExpr = """
                (
                    b.batter_runs
                    + CASE WHEN b.wides_runs > 0 THEN b.wides_runs
                           WHEN b.extra_type = 'WIDE' THEN b.extras
                           ELSE 0 END
                    + CASE WHEN b.noballs_runs > 0 THEN b.noballs_runs
                           WHEN b.extra_type = 'NO_BALL' THEN LEAST(1, b.extras)
                           ELSE 0 END
                )
                """;

        final String playerMatchSql;
        final String recentScoresSql;
        if (hasPlayerIds) {
            params.addValue("playerIds", resolvedPlayerIds);
            playerMatchSql = buildPlayerIdAggregateSql(bowlerRunsExpr);
            recentScoresSql = """
                    SELECT
                        m.team_a,
                        m.team_b,
                        m.format,
                        b.innings_number,
                        SUM(CASE WHEN (
                            b.batter_player_id IN (:playerIds)
                            OR (b.batter_player_id IS NULL AND LOWER(b.batter) IN (:exactLowerNames))
                        ) THEN b.batter_runs ELSE 0 END) AS runs
                    FROM ball_events b
                    JOIN matches m ON m.id = b.match_id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND b.is_super_over = FALSE
                      AND (:hasFormat = FALSE OR m.format = :format)
                      AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                      AND (
                            b.batter_player_id IN (:playerIds)
                            OR (b.batter_player_id IS NULL AND LOWER(b.batter) IN (:exactLowerNames))
                            OR (b.wicket = TRUE AND (
                                b.dismissed_player_id IN (:playerIds)
                                OR (b.dismissed_player_id IS NULL AND LOWER(COALESCE(b.dismissed_batter, '')) IN (:exactLowerNames))
                            ))
                      )
                    GROUP BY m.id, b.innings_number, m.team_a, m.team_b, m.format, m.match_date, m.created_at
                    ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC, b.innings_number DESC
                    LIMIT 5
                    """;
        } else {
            params.addValue("substringPattern", substringPattern);
            playerMatchSql = buildPlayerLegacyNameAggregateSql(bowlerRunsExpr);
            recentScoresSql = """
                    SELECT
                        m.team_a,
                        m.team_b,
                        m.format,
                        b.innings_number,
                        SUM(CASE WHEN (
                            b.batter_player_id IS NULL
                            AND (LOWER(b.batter) IN (:exactLowerNames) OR LOWER(b.batter) LIKE :substringPattern)
                        ) THEN b.batter_runs ELSE 0 END) AS runs
                    FROM ball_events b
                    JOIN matches m ON m.id = b.match_id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND b.is_super_over = FALSE
                      AND (:hasFormat = FALSE OR m.format = :format)
                      AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                      AND (
                            (b.batter_player_id IS NULL AND (
                                LOWER(b.batter) IN (:exactLowerNames)
                                OR LOWER(b.batter) LIKE :substringPattern
                            ))
                            OR (b.wicket = TRUE AND b.dismissed_player_id IS NULL AND (
                                LOWER(COALESCE(b.dismissed_batter, '')) IN (:exactLowerNames)
                                OR LOWER(COALESCE(b.dismissed_batter, '')) LIKE :substringPattern
                            ))
                      )
                    GROUP BY m.id, b.innings_number, m.team_a, m.team_b, m.format, m.match_date, m.created_at
                    ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC, b.innings_number DESC
                    LIMIT 5
                    """;
        }

        List<PlayerAggregateRow> rows = namedJdbc.query(playerMatchSql, params, (rs, rowNum) -> new PlayerAggregateRow(
                rs.getString("match_format"),
                rs.getString("season_label"),
                rs.getInt("matches_count"),
                rs.getInt("innings_batted"),
                rs.getInt("runs"),
                rs.getInt("balls_faced"),
                rs.getInt("dismissals"),
                rs.getInt("fours"),
                rs.getInt("sixes"),
                rs.getInt("highest_score"),
                rs.getInt("fifties"),
                rs.getInt("hundreds"),
                rs.getInt("bowling_innings"),
                rs.getInt("bowling_balls"),
                rs.getInt("runs_conceded"),
                rs.getInt("wickets"),
                rs.getInt("four_w_hauls"),
                rs.getInt("five_w_hauls"),
                toNullableInt(rs.getObject("best_wickets")),
                toNullableInt(rs.getObject("best_runs"))
        ));

        if (rows.isEmpty()) {
            return emptyPlayerProfile(
                    displayName,
                    parsedFormat != null ? parsedFormat.name() : null,
                    seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null,
                    "INSUFFICIENT_DATA",
                    "No canonical public archive deliveries found for " + displayName + " under the active filters.",
                    List.of()
            );
        }

        PlayerStatsAccumulator overall = new PlayerStatsAccumulator();
        Map<String, PlayerStatsAccumulator> byFormatMap = new LinkedHashMap<>();
        Map<String, PlayerStatsAccumulator> bySeasonMap = new LinkedHashMap<>();

        for (PlayerAggregateRow row : rows) {
            overall.add(row);
            byFormatMap.computeIfAbsent(row.format(), ignored -> new PlayerStatsAccumulator()).add(row);
            bySeasonMap.computeIfAbsent(row.season(), ignored -> new PlayerStatsAccumulator()).add(row);
        }

        List<PlayerFormatStatsDto> byFormat = byFormatMap.entrySet().stream()
                .sorted(Comparator.comparing(e -> formatOrder(e.getKey())))
                .map(e -> e.getValue().toFormatDto(e.getKey()))
                .toList();

        List<PlayerSeasonStatsDto> bySeason = bySeasonMap.entrySet().stream()
                .sorted((a, b) -> b.getKey().compareToIgnoreCase(a.getKey()))
                .map(e -> e.getValue().toSeasonDto(e.getKey()))
                .toList();

        List<PlayerInningsScoreDto> recentScores = namedJdbc.query(recentScoresSql, params, (rs, rowNum) ->
                new PlayerInningsScoreDto(
                        rs.getInt("runs"),
                        rs.getString("team_a") + " vs " + rs.getString("team_b"),
                        rs.getString("format")
                )
        );

        String roleSummary = deriveRoleSummary(overall);

        return new PlayerProfileDto(
                displayName,
                roleSummary,
                true,
                overall.matches,
                overall.runs,
                overall.ballsFaced,
                overall.battingAverage(),
                overall.battingStrikeRate(),
                overall.fours,
                overall.sixes,
                overall.highestScore,
                overall.wickets,
                overall.bowlingEconomy(),
                recentScores,
                "CRICSHEET_ARCHIVE",
                resolvedPlayerId,
                canonicalName,
                cricsheetPersonId,
                "READY",
                "Aggregated across " + overall.matches + " canonical archived match(es).",
                List.of(),
                overall.inningsBatted,
                overall.notOuts(),
                overall.fifties,
                overall.hundreds,
                overall.bowlingInnings,
                overall.bowlingBalls,
                overall.runsConceded,
                overall.bowlingAverage(),
                overall.bowlingStrikeRate(),
                overall.bestBowling(),
                overall.matches,
                byFormat,
                bySeason,
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    @Transactional(readOnly = true)
    public TeamProfileDto getTeamProfile(String teamName) {
        return getTeamProfile(teamName, null, null);
    }

    @Transactional(readOnly = true)
    public TeamProfileDto getTeamProfile(String teamName, String formatFilter, String seasonFilter) {
        String clean = teamName != null ? teamName.trim() : "";
        if (clean.isEmpty()) {
            return emptyTeamProfile("", null, null, "INSUFFICIENT_DATA",
                    "Enter a team name to inspect archived performance intelligence.", List.of());
        }

        MatchFormat parsedFormat = parseOptionalFormat(formatFilter);
        String cleanSeason = normalizeOptionalLower(seasonFilter);
        String teamLower = clean.toLowerCase(Locale.ROOT);

        MapSqlParameterSource nameParams = new MapSqlParameterSource().addValue("teamLower", teamLower);
        List<TeamMetadataRow> metaRows = namedJdbc.query("""
                SELECT name, short_name, normalized_name
                FROM teams
                WHERE normalized_name = :teamLower
                   OR LOWER(COALESCE(short_name, '')) = :teamLower
                ORDER BY CASE WHEN normalized_name = :teamLower THEN 0 ELSE 1 END, name ASC
                LIMIT 10
                """, nameParams, (rs, rn) -> new TeamMetadataRow(
                rs.getString("name"),
                rs.getString("short_name"),
                rs.getString("normalized_name")
        ));

        TeamMetadataRow exactTeam = metaRows.stream()
                .filter(r -> teamLower.equals(r.normalizedName()))
                .findFirst()
                .orElse(null);

        if (exactTeam == null && metaRows.size() > 1) {
            List<String> ambiguousTeams = metaRows.stream().map(TeamMetadataRow::name).distinct().toList();
            return emptyTeamProfile(
                    clean,
                    parsedFormat != null ? parsedFormat.name() : null,
                    seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null,
                    "AMBIGUOUS",
                    "Multiple archived teams share short name '" + clean + "': " + String.join(", ", ambiguousTeams) + ". Query by full team name.",
                    ambiguousTeams
            );
        }

        TeamMetadataRow chosenTeam = exactTeam != null ? exactTeam : (metaRows.size() == 1 ? metaRows.get(0) : null);
        String canonicalTeamName = chosenTeam != null ? chosenTeam.name() : clean;
        String resolvedTeamLower = canonicalTeamName.trim().toLowerCase(Locale.ROOT);
        String shortName = (chosenTeam != null && chosenTeam.shortName() != null && !chosenTeam.shortName().isBlank())
                ? chosenTeam.shortName().trim()
                : abbreviate(canonicalTeamName);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("teamLower", resolvedTeamLower)
                .addValue("hasFormat", parsedFormat != null)
                .addValue("format", parsedFormat != null ? parsedFormat.name() : "")
                .addValue("hasSeason", cleanSeason != null)
                .addValue("season", cleanSeason != null ? cleanSeason : "");

        String teamMatchAggSql = """
                WITH team_matches AS (
                    SELECT
                        m.id,
                        m.format,
                        COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), 'Unknown') AS season_label,
                        m.outcome_type,
                        m.winner_team,
                        m.batting_first_team,
                        m.toss_winner_team,
                        m.match_date,
                        m.created_at
                    FROM matches m
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND (LOWER(TRIM(m.team_a)) = :teamLower OR LOWER(TRIM(m.team_b)) = :teamLower)
                      AND (:hasFormat = FALSE OR m.format = :format)
                      AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                ),
                match_innings_runs AS (
                    SELECT
                        tm.id AS match_id,
                        SUM(CASE WHEN LOWER(TRIM(i.batting_team)) = :teamLower THEN COALESCE(be.total_runs, 0) ELSE 0 END) AS runs_for,
                        SUM(CASE WHEN LOWER(TRIM(i.batting_team)) <> :teamLower THEN COALESCE(be.total_runs, 0) ELSE 0 END) AS runs_against,
                        MAX(CASE WHEN LOWER(TRIM(i.batting_team)) = :teamLower THEN 1 ELSE 0 END) AS has_for,
                        MAX(CASE WHEN LOWER(TRIM(i.batting_team)) <> :teamLower THEN 1 ELSE 0 END) AS has_against
                    FROM team_matches tm
                    LEFT JOIN innings i ON i.match_id = tm.id AND i.is_super_over = FALSE
                    LEFT JOIN (
                        SELECT match_id, innings_number, SUM(total_runs) AS total_runs
                        FROM ball_events
                        WHERE is_super_over = FALSE
                        GROUP BY match_id, innings_number
                    ) be ON be.match_id = i.match_id AND be.innings_number = i.innings_number
                    GROUP BY tm.id
                )
                SELECT
                    tm.format,
                    tm.season_label,
                    COUNT(*) AS matches_played,
                    SUM(CASE WHEN tm.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(tm.winner_team, ''))) = :teamLower THEN 1 ELSE 0 END) AS wins,
                    SUM(CASE WHEN tm.outcome_type = 'WIN' AND tm.winner_team IS NOT NULL AND LOWER(TRIM(tm.winner_team)) <> :teamLower THEN 1 ELSE 0 END) AS losses,
                    SUM(CASE WHEN tm.outcome_type = 'TIE' THEN 1 ELSE 0 END) AS ties,
                    SUM(CASE WHEN tm.outcome_type = 'DRAW' THEN 1 ELSE 0 END) AS draws,
                    SUM(CASE WHEN tm.outcome_type = 'NO_RESULT' THEN 1 ELSE 0 END) AS no_result,
                    SUM(CASE WHEN tm.outcome_type <> 'IN_PROGRESS' AND LOWER(TRIM(COALESCE(tm.batting_first_team, ''))) = :teamLower THEN 1 ELSE 0 END) AS bat_first_matches,
                    SUM(CASE WHEN tm.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(tm.batting_first_team, ''))) = :teamLower AND LOWER(TRIM(COALESCE(tm.winner_team, ''))) = :teamLower THEN 1 ELSE 0 END) AS bat_first_wins,
                    SUM(CASE WHEN tm.outcome_type <> 'IN_PROGRESS' AND tm.batting_first_team IS NOT NULL AND TRIM(tm.batting_first_team) <> '' AND LOWER(TRIM(tm.batting_first_team)) <> :teamLower THEN 1 ELSE 0 END) AS chase_matches,
                    SUM(CASE WHEN tm.outcome_type = 'WIN' AND tm.batting_first_team IS NOT NULL AND TRIM(tm.batting_first_team) <> '' AND LOWER(TRIM(tm.batting_first_team)) <> :teamLower AND LOWER(TRIM(COALESCE(tm.winner_team, ''))) = :teamLower THEN 1 ELSE 0 END) AS chase_wins,
                    SUM(CASE WHEN LOWER(TRIM(COALESCE(tm.toss_winner_team, ''))) = :teamLower THEN 1 ELSE 0 END) AS toss_wins,
                    SUM(CASE WHEN mir.has_for = 1 THEN mir.runs_for ELSE 0 END) AS total_runs_for,
                    SUM(CASE WHEN mir.has_for = 1 THEN 1 ELSE 0 END) AS runs_for_matches,
                    SUM(CASE WHEN mir.has_against = 1 THEN mir.runs_against ELSE 0 END) AS total_runs_against,
                    SUM(CASE WHEN mir.has_against = 1 THEN 1 ELSE 0 END) AS runs_against_matches
                FROM team_matches tm
                LEFT JOIN match_innings_runs mir ON mir.match_id = tm.id
                GROUP BY tm.format, tm.season_label
                ORDER BY tm.season_label DESC, tm.format ASC
                """;

        List<TeamAggregateRow> rows = namedJdbc.query(teamMatchAggSql, params, (rs, rn) -> new TeamAggregateRow(
                rs.getString("format"),
                rs.getString("season_label"),
                rs.getInt("matches_played"),
                rs.getInt("wins"),
                rs.getInt("losses"),
                rs.getInt("ties"),
                rs.getInt("draws"),
                rs.getInt("no_result"),
                rs.getInt("bat_first_matches"),
                rs.getInt("bat_first_wins"),
                rs.getInt("chase_matches"),
                rs.getInt("chase_wins"),
                rs.getInt("toss_wins"),
                rs.getInt("total_runs_for"),
                rs.getInt("runs_for_matches"),
                rs.getInt("total_runs_against"),
                rs.getInt("runs_against_matches")
        ));

        if (rows.isEmpty()) {
            return emptyTeamProfile(
                    canonicalTeamName,
                    parsedFormat != null ? parsedFormat.name() : null,
                    seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null,
                    "INSUFFICIENT_DATA",
                    "No canonical public archive matches recorded for " + canonicalTeamName + " under the active filters.",
                    List.of()
            );
        }

        TeamStatsAccumulator overall = new TeamStatsAccumulator();
        Map<String, TeamStatsAccumulator> byFormatMap = new LinkedHashMap<>();
        Map<String, TeamStatsAccumulator> bySeasonMap = new LinkedHashMap<>();

        for (TeamAggregateRow r : rows) {
            overall.add(r);
            byFormatMap.computeIfAbsent(r.format(), ignored -> new TeamStatsAccumulator()).add(r);
            bySeasonMap.computeIfAbsent(r.season(), ignored -> new TeamStatsAccumulator()).add(r);
        }

        List<TeamFormatStatsDto> byFormat = byFormatMap.entrySet().stream()
                .sorted(Comparator.comparing(e -> formatOrder(e.getKey())))
                .map(e -> e.getValue().toFormatDto(e.getKey()))
                .toList();

        List<TeamSeasonStatsDto> bySeason = bySeasonMap.entrySet().stream()
                .sorted((a, b) -> b.getKey().compareToIgnoreCase(a.getKey()))
                .map(e -> e.getValue().toSeasonDto(e.getKey()))
                .toList();

        String recentFixturesSql = """
                SELECT m.id, m.team_a, m.team_b, m.format, m.outcome_type, m.winner_team, m.result_summary
                FROM matches m
                LEFT JOIN seasons s ON m.season_id = s.id
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND (LOWER(TRIM(m.team_a)) = :teamLower OR LOWER(TRIM(m.team_b)) = :teamLower)
                  AND (:hasFormat = FALSE OR m.format = :format)
                  AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC, m.id DESC
                LIMIT 10
                """;

        List<String> recentForm = new ArrayList<>();
        List<SearchMatchHit> fixtures = namedJdbc.query(recentFixturesSql, params, (rs, rn) -> {
            String outcome = rs.getString("outcome_type");
            String winner = rs.getString("winner_team");
            String resultSummary = rs.getString("result_summary");
            if (recentForm.size() < 5 && outcome != null && !"IN_PROGRESS".equalsIgnoreCase(outcome)) {
                if ("WIN".equalsIgnoreCase(outcome) && winner != null) {
                    recentForm.add(winner.trim().equalsIgnoreCase(canonicalTeamName) ? "W" : "L");
                } else if ("TIE".equalsIgnoreCase(outcome)) {
                    recentForm.add("T");
                } else if ("DRAW".equalsIgnoreCase(outcome)) {
                    recentForm.add("D");
                } else {
                    recentForm.add("N");
                }
            }
            return new SearchMatchHit(
                    rs.getObject("id", UUID.class).toString(),
                    "LOCAL",
                    rs.getString("team_a") + " vs " + rs.getString("team_b"),
                    rs.getString("format"),
                    resultSummary != null && !resultSummary.isBlank() ? resultSummary : outcome
            );
        });

        String topBattersSql = """
                SELECT
                    COALESCE(NULLIF(TRIM(MAX(p.display_name)), ''), MIN(b.batter)) AS player_name,
                    COUNT(DISTINCT b.match_id) AS matches_count,
                    SUM(b.batter_runs) AS runs,
                    SUM(CASE WHEN b.extra_type <> 'WIDE' THEN 1 ELSE 0 END) AS balls_faced
                FROM ball_events b
                JOIN innings i ON i.match_id = b.match_id AND i.innings_number = b.innings_number AND i.is_super_over = FALSE
                JOIN matches m ON m.id = b.match_id
                LEFT JOIN seasons s ON m.season_id = s.id
                LEFT JOIN players p ON p.id = b.batter_player_id
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND b.is_super_over = FALSE
                  AND LOWER(TRIM(i.batting_team)) = :teamLower
                  AND (:hasFormat = FALSE OR m.format = :format)
                  AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                GROUP BY COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.batter)))
                ORDER BY runs DESC, balls_faced ASC, player_name ASC, COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.batter))) ASC
                LIMIT 5
                """;

        List<TeamPlayerLeaderDto> topBatters = namedJdbc.query(topBattersSql, params, (rs, rn) -> {
            int runs = rs.getInt("runs");
            int balls = rs.getInt("balls_faced");
            double sr = balls > 0 ? round2((runs * 100.0) / balls) : 0.0;
            return new TeamPlayerLeaderDto(rs.getString("player_name"), rs.getInt("matches_count"), runs, sr);
        });

        String topBowlersSql = """
                SELECT
                    COALESCE(NULLIF(TRIM(MAX(p.display_name)), ''), MIN(b.bowler)) AS player_name,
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
                JOIN matches m ON m.id = b.match_id
                LEFT JOIN seasons s ON m.season_id = s.id
                LEFT JOIN players p ON p.id = b.bowler_player_id
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND b.is_super_over = FALSE
                  AND LOWER(TRIM(i.bowling_team)) = :teamLower
                  AND (:hasFormat = FALSE OR m.format = :format)
                  AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                GROUP BY COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.bowler)))
                HAVING SUM(CASE WHEN b.wicket = TRUE AND b.dismissal_type IN ('BOWLED','CAUGHT','LBW','STUMPED','HIT_WICKET') THEN 1 ELSE 0 END) > 0
                    OR SUM(CASE WHEN b.legal_delivery = TRUE THEN 1 ELSE 0 END) > 0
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

        List<TeamPlayerLeaderDto> topBowlers = namedJdbc.query(topBowlersSql, params, (rs, rn) -> {
            int balls = rs.getInt("legal_balls");
            int runsConceded = rs.getInt("runs_conceded");
            double econ = balls > 0 ? round2((runsConceded * 6.0) / balls) : 0.0;
            return new TeamPlayerLeaderDto(rs.getString("player_name"), rs.getInt("matches_count"), rs.getInt("wickets"), econ);
        });

        return new TeamProfileDto(
                canonicalTeamName,
                shortName,
                overall.wins,
                overall.losses,
                overall.noResult,
                List.copyOf(recentForm),
                fixtures,
                true,
                overall.ties,
                overall.draws,
                overall.matchesPlayed,
                overall.winPercentage(),
                overall.battingFirstMatches,
                overall.battingFirstWins,
                overall.chasingMatches,
                overall.chasingWins,
                overall.tossWins,
                parsedFormat != null ? parsedFormat.name() : null,
                seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null,
                "CRICSHEET_ARCHIVE",
                "READY",
                "Aggregated across " + overall.matchesPlayed + " canonical archived match(es).",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION,
                byFormat,
                bySeason,
                topBatters,
                topBowlers,
                List.of()
        );
    }

    @Transactional(readOnly = true)
    public List<NotificationItemDto> getNotifications() {
        List<NotificationItemDto> items = new ArrayList<>();
        LiveDashboardResponse dash = cacheService.getDashboard(false);
        for (NormalizedMatchSummary m : dash.liveMatches()) {
            items.add(new NotificationItemDto(
                    "live-" + m.matchId(),
                    m.name(),
                    m.statusText(),
                    "Live",
                    "LIVE",
                    m.matchId()
            ));
        }
        for (NormalizedMatchSummary u : dash.upcomingMatches().stream().limit(3).toList()) {
            items.add(new NotificationItemDto(
                    "up-" + u.matchId(),
                    u.name(),
                    u.statusText(),
                    "Upcoming",
                    "FIXTURE",
                    u.matchId()
            ));
        }
        if (items.isEmpty()) {
            items.add(new NotificationItemDto(
                    "status-1",
                    "CrickBro Intelligence",
                    dash.providerNotice() != null ? dash.providerNotice() : "Import Cricsheet matches or open live matches to receive alerts.",
                    "Now",
                    "INFO",
                    null
            ));
        }
        return items;
    }

    @Transactional
    public UserPreferenceDto getPreferences(String ignoredClientId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        UserPreferenceEntity pref = preferenceRepository.findByOwnerUserId(userId)
                .orElseGet(() -> createDefaultUserPreference(userId));
        return toDto(pref);
    }

    @Transactional
    public UserPreferenceDto savePreferences(UserPreferenceDto req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        UserPreferenceEntity pref = preferenceRepository.findByOwnerUserId(userId)
                .orElseGet(() -> createDefaultUserPreference(userId));
        if (req.displayName() != null && !req.displayName().isBlank()) pref.setDisplayName(req.displayName().trim());
        if (req.email() != null && !req.email().isBlank()) pref.setEmail(req.email().trim());
        if (req.favoriteTeams() != null) pref.setFavoriteTeamsJson(writeList(req.favoriteTeams()));
        if (req.favoritePlayers() != null) pref.setFavoritePlayersJson(writeList(req.favoritePlayers()));
        pref.setNotificationsEnabled(req.notificationsEnabled());
        if (req.streamingQuality() != null && !req.streamingQuality().isBlank()) pref.setStreamingQuality(req.streamingQuality().trim());
        pref.setDataSaver(req.dataSaver());
        pref.setUpdatedAt(Instant.now());
        preferenceRepository.save(pref);
        return toDto(pref);
    }

    private UserPreferenceEntity createDefaultUserPreference(UUID userId) {
        var profileOpt = userProfileRepository.findById(userId);
        String displayName = profileOpt.map(p -> p.getDisplayName() != null && !p.getDisplayName().isBlank() ? p.getDisplayName() : "CrickBro Fan")
                .orElse("CrickBro Fan");
        String email = profileOpt.map(p -> p.getEmail() != null && !p.getEmail().isBlank() ? p.getEmail() : "fan@crickbro.app")
                .orElse("fan@crickbro.app");
        UserPreferenceEntity entity = new UserPreferenceEntity(
                "user-" + userId, displayName, email,
                "[]", "[]",
                true, "Auto HD", false, Instant.now()
        );
        entity.setOwnerUserId(userId);
        return preferenceRepository.save(entity);
    }

    private UserPreferenceDto toDto(UserPreferenceEntity e) {
        return new UserPreferenceDto(
                e.getClientId(),
                e.getDisplayName(),
                e.getEmail(),
                parseList(e.getFavoriteTeamsJson()),
                parseList(e.getFavoritePlayersJson()),
                e.isNotificationsEnabled(),
                e.getStreamingQuality(),
                e.isDataSaver()
        );
    }

    private List<String> parseList(String json) {
        try {
            return objectMapper.readValue(json, LIST_STRING);
        } catch (Exception e) {
            return List.of();
        }
    }

    private String writeList(List<String> list) {
        try {
            return objectMapper.writeValueAsString(list);
        } catch (Exception e) {
            return "[]";
        }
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

    private static String normalizeOptionalLower(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw.trim())) {
            return null;
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static int formatOrder(String format) {
        return switch (format != null ? format.toUpperCase(Locale.ROOT) : "") {
            case "T20" -> 0;
            case "ODI" -> 1;
            case "TEST" -> 2;
            default -> 3;
        };
    }

    private static Integer toNullableInt(Object val) {
        return val instanceof Number n ? n.intValue() : null;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String deriveRoleSummary(PlayerStatsAccumulator acc) {
        if (acc.inningsBatted > 0 && acc.bowlingBalls >= 12 && acc.wickets > 0) {
            return "Archived All-Rounder";
        }
        if (acc.bowlingBalls > acc.ballsFaced && acc.wickets > 0) {
            return "Archived Bowler";
        }
        if (acc.inningsBatted > 0) {
            return "Archived Batter";
        }
        return "Archived Cricsheet Player";
    }

    private static PlayerProfileDto emptyPlayerProfile(
            String name,
            String formatFilter,
            String seasonFilter,
            String status,
            String statusMessage,
            List<PlayerCandidate> ambiguousCandidates
    ) {
        return new PlayerProfileDto(
                name,
                status.equals("AMBIGUOUS") ? "Multiple archived players match query" : "No archived innings recorded yet",
                false,
                0, 0, 0, null, 0.0, 0, 0, 0, 0, 0.0, List.of(), "NO_ARCHIVE_DATA",
                null, name, null, status, statusMessage, ambiguousCandidates,
                0, 0, 0, 0, 0, 0, 0, null, null, null, 0,
                List.of(), List.of(), PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private static String buildPlayerIdAggregateSql(String bowlerRunsExpr) {
        return """
                WITH scoped_balls AS (
                    SELECT
                        m.id AS match_id,
                        m.format AS match_format,
                        COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), 'Unknown') AS season_label,
                        b.innings_number,
                        b.batter_runs,
                        b.wides_runs,
                        b.noballs_runs,
                        b.extras,
                        b.extra_type,
                        b.legal_delivery,
                        b.wicket,
                        b.dismissal_type,
                        (
                            b.batter_player_id IN (:playerIds)
                            OR (b.batter_player_id IS NULL AND LOWER(b.batter) IN (:exactLowerNames))
                        ) AS is_bat,
                        (
                            b.bowler_player_id IN (:playerIds)
                            OR (b.bowler_player_id IS NULL AND LOWER(b.bowler) IN (:exactLowerNames))
                        ) AS is_bowl,
                        (
                            b.wicket = TRUE AND (
                                b.dismissed_player_id IN (:playerIds)
                                OR (b.dismissed_player_id IS NULL AND LOWER(COALESCE(b.dismissed_batter, '')) IN (:exactLowerNames))
                            )
                        ) AS is_dismissed
                    FROM ball_events b
                    JOIN matches m ON m.id = b.match_id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND b.is_super_over = FALSE
                      AND (:hasFormat = FALSE OR m.format = :format)
                      AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                      AND (
                            b.batter_player_id IN (:playerIds)
                            OR b.bowler_player_id IN (:playerIds)
                            OR b.dismissed_player_id IN (:playerIds)
                            OR (b.batter_player_id IS NULL AND LOWER(b.batter) IN (:exactLowerNames))
                            OR (b.bowler_player_id IS NULL AND LOWER(b.bowler) IN (:exactLowerNames))
                            OR (b.wicket = TRUE AND b.dismissed_player_id IS NULL AND LOWER(COALESCE(b.dismissed_batter, '')) IN (:exactLowerNames))
                      )
                )
                """ + playerAggregateTailSql(bowlerRunsExpr);
    }

    private static String buildPlayerLegacyNameAggregateSql(String bowlerRunsExpr) {
        return """
                WITH scoped_balls AS (
                    SELECT
                        m.id AS match_id,
                        m.format AS match_format,
                        COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), 'Unknown') AS season_label,
                        b.innings_number,
                        b.batter_runs,
                        b.wides_runs,
                        b.noballs_runs,
                        b.extras,
                        b.extra_type,
                        b.legal_delivery,
                        b.wicket,
                        b.dismissal_type,
                        (
                            b.batter_player_id IS NULL AND (
                                LOWER(b.batter) IN (:exactLowerNames)
                                OR LOWER(b.batter) LIKE :substringPattern
                            )
                        ) AS is_bat,
                        (
                            b.bowler_player_id IS NULL AND (
                                LOWER(b.bowler) IN (:exactLowerNames)
                                OR LOWER(b.bowler) LIKE :substringPattern
                            )
                        ) AS is_bowl,
                        (
                            b.wicket = TRUE AND b.dismissed_player_id IS NULL AND (
                                LOWER(COALESCE(b.dismissed_batter, '')) IN (:exactLowerNames)
                                OR LOWER(COALESCE(b.dismissed_batter, '')) LIKE :substringPattern
                            )
                        ) AS is_dismissed
                    FROM ball_events b
                    JOIN matches m ON m.id = b.match_id
                    LEFT JOIN seasons s ON m.season_id = s.id
                    WHERE m.canonical_archive = TRUE
                      AND m.visibility = 'PUBLIC'
                      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                      AND b.is_super_over = FALSE
                      AND (:hasFormat = FALSE OR m.format = :format)
                      AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                      AND (
                            (b.batter_player_id IS NULL AND (
                                LOWER(b.batter) IN (:exactLowerNames)
                                OR LOWER(b.batter) LIKE :substringPattern
                            ))
                            OR (b.bowler_player_id IS NULL AND (
                                LOWER(b.bowler) IN (:exactLowerNames)
                                OR LOWER(b.bowler) LIKE :substringPattern
                            ))
                            OR (b.wicket = TRUE AND b.dismissed_player_id IS NULL AND (
                                LOWER(COALESCE(b.dismissed_batter, '')) IN (:exactLowerNames)
                                OR LOWER(COALESCE(b.dismissed_batter, '')) LIKE :substringPattern
                            ))
                      )
                )
                """ + playerAggregateTailSql(bowlerRunsExpr);
    }

    private static String playerAggregateTailSql(String bowlerRunsExpr) {
        return """
                , per_innings AS (
                    SELECT
                        match_id,
                        match_format,
                        season_label,
                        innings_number,
                        MAX(CASE WHEN is_bat OR is_dismissed THEN 1 ELSE 0 END) AS batted_inn,
                        SUM(CASE WHEN is_bat THEN batter_runs ELSE 0 END) AS bat_runs,
                        SUM(CASE WHEN is_bat AND extra_type <> 'WIDE' THEN 1 ELSE 0 END) AS bat_balls,
                        SUM(CASE WHEN is_bat AND batter_runs = 4 THEN 1 ELSE 0 END) AS bat_fours,
                        SUM(CASE WHEN is_bat AND batter_runs = 6 THEN 1 ELSE 0 END) AS bat_sixes,
                        SUM(CASE WHEN is_dismissed AND (dismissal_type IS NULL OR dismissal_type <> 'RETIRED_HURT') THEN 1 ELSE 0 END) AS bat_outs,
                        MAX(CASE WHEN is_bowl THEN 1 ELSE 0 END) AS bowled_inn,
                        SUM(CASE WHEN is_bowl AND legal_delivery = TRUE THEN 1 ELSE 0 END) AS bowl_balls,
                        SUM(CASE WHEN is_bowl THEN %s ELSE 0 END) AS bowl_runs_conceded,
                        SUM(CASE WHEN is_bowl AND wicket = TRUE AND dismissal_type IN ('BOWLED','CAUGHT','LBW','STUMPED','HIT_WICKET') THEN 1 ELSE 0 END) AS bowl_wickets
                    FROM scoped_balls b
                    WHERE is_bat OR is_bowl OR is_dismissed
                    GROUP BY match_id, match_format, season_label, innings_number
                ),
                best_spell_per_bucket AS (
                    SELECT DISTINCT ON (match_format, season_label)
                        match_format,
                        season_label,
                        bowl_wickets AS best_wickets,
                        bowl_runs_conceded AS best_runs
                    FROM per_innings
                    WHERE bowled_inn = 1
                    ORDER BY match_format, season_label, bowl_wickets DESC, bowl_runs_conceded ASC
                )
                SELECT
                    pi.match_format,
                    pi.season_label,
                    COUNT(DISTINCT pi.match_id) AS matches_count,
                    SUM(pi.batted_inn) AS innings_batted,
                    SUM(pi.bat_runs) AS runs,
                    SUM(pi.bat_balls) AS balls_faced,
                    SUM(pi.bat_outs) AS dismissals,
                    SUM(pi.bat_fours) AS fours,
                    SUM(pi.bat_sixes) AS sixes,
                    COALESCE(MAX(CASE WHEN pi.batted_inn = 1 THEN pi.bat_runs END), 0) AS highest_score,
                    SUM(CASE WHEN pi.batted_inn = 1 AND pi.bat_runs >= 50 AND pi.bat_runs < 100 THEN 1 ELSE 0 END) AS fifties,
                    SUM(CASE WHEN pi.batted_inn = 1 AND pi.bat_runs >= 100 THEN 1 ELSE 0 END) AS hundreds,
                    SUM(pi.bowled_inn) AS bowling_innings,
                    SUM(pi.bowl_balls) AS bowling_balls,
                    SUM(pi.bowl_runs_conceded) AS runs_conceded,
                    SUM(pi.bowl_wickets) AS wickets,
                    SUM(CASE WHEN pi.bowled_inn = 1 AND pi.bowl_wickets = 4 THEN 1 ELSE 0 END) AS four_w_hauls,
                    SUM(CASE WHEN pi.bowled_inn = 1 AND pi.bowl_wickets >= 5 THEN 1 ELSE 0 END) AS five_w_hauls,
                    MAX(bs.best_wickets) AS best_wickets,
                    MAX(bs.best_runs) AS best_runs
                FROM per_innings pi
                LEFT JOIN best_spell_per_bucket bs
                  ON bs.match_format = pi.match_format
                 AND bs.season_label = pi.season_label
                GROUP BY pi.match_format, pi.season_label
                ORDER BY pi.season_label DESC, pi.match_format ASC
                """.formatted(bowlerRunsExpr);
    }

    private static TeamProfileDto emptyTeamProfile(
            String name,
            String formatFilter,
            String seasonFilter,
            String status,
            String statusMessage,
            List<String> ambiguousTeamCandidates
    ) {
        return new TeamProfileDto(
                name,
                abbreviate(name),
                0, 0, 0, List.of(), List.of(), false,
                0, 0, 0, null, 0, 0, 0, 0, 0,
                formatFilter, seasonFilter,
                "NO_ARCHIVE_DATA", status, statusMessage,
                PlayerMatchupService.CRICSHEET_ATTRIBUTION,
                List.of(), List.of(), List.of(), List.of(), ambiguousTeamCandidates
        );
    }

    private static String abbreviate(String name) {
        if (name == null || name.isBlank()) return "TM";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return name.trim().substring(0, Math.min(3, name.trim().length())).toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty() && sb.length() < 4) sb.append(Character.toUpperCase(p.charAt(0)));
        }
        return sb.toString();
    }

    private record TeamMetadataRow(String name, String shortName, String normalizedName) {
    }

    private record PlayerAggregateRow(
            String format,
            String season,
            int matches,
            int inningsBatted,
            int runs,
            int ballsFaced,
            int dismissals,
            int fours,
            int sixes,
            int highestScore,
            int fifties,
            int hundreds,
            int bowlingInnings,
            int bowlingBalls,
            int runsConceded,
            int wickets,
            int fourWicketHauls,
            int fiveWicketHauls,
            Integer bestWickets,
            Integer bestRuns
    ) {
    }

    private static final class PlayerStatsAccumulator {
        int matches;
        int inningsBatted;
        int runs;
        int ballsFaced;
        int dismissals;
        int fours;
        int sixes;
        int highestScore;
        int fifties;
        int hundreds;
        int bowlingInnings;
        int bowlingBalls;
        int runsConceded;
        int wickets;
        int fourWicketHauls;
        int fiveWicketHauls;
        Integer bestWickets;
        Integer bestRuns;

        void add(PlayerAggregateRow r) {
            matches += r.matches();
            inningsBatted += r.inningsBatted();
            runs += r.runs();
            ballsFaced += r.ballsFaced();
            dismissals += r.dismissals();
            fours += r.fours();
            sixes += r.sixes();
            highestScore = Math.max(highestScore, r.highestScore());
            fifties += r.fifties();
            hundreds += r.hundreds();
            bowlingInnings += r.bowlingInnings();
            bowlingBalls += r.bowlingBalls();
            runsConceded += r.runsConceded();
            wickets += r.wickets();
            fourWicketHauls += r.fourWicketHauls();
            fiveWicketHauls += r.fiveWicketHauls();
            if (r.bestWickets() != null && r.bestRuns() != null) {
                if (bestWickets == null
                        || r.bestWickets() > bestWickets
                        || (r.bestWickets().equals(bestWickets) && r.bestRuns() < bestRuns)) {
                    bestWickets = r.bestWickets();
                    bestRuns = r.bestRuns();
                }
            }
        }

        int notOuts() {
            return Math.max(0, inningsBatted - dismissals);
        }

        Double battingAverage() {
            return dismissals > 0 ? round2((double) runs / dismissals) : null;
        }

        double battingStrikeRate() {
            return ballsFaced > 0 ? round2((runs * 100.0) / ballsFaced) : 0.0;
        }

        double bowlingEconomy() {
            return bowlingBalls > 0 ? round2((runsConceded * 6.0) / bowlingBalls) : 0.0;
        }

        Double bowlingAverage() {
            return wickets > 0 ? round2((double) runsConceded / wickets) : null;
        }

        Double bowlingStrikeRate() {
            return wickets > 0 ? round2((double) bowlingBalls / wickets) : null;
        }

        String bestBowling() {
            return (bowlingInnings > 0 && bestWickets != null && bestRuns != null)
                    ? bestWickets + "/" + bestRuns
                    : null;
        }

        PlayerFormatStatsDto toFormatDto(String format) {
            return new PlayerFormatStatsDto(
                    format, matches, inningsBatted, runs, ballsFaced, notOuts(),
                    battingAverage(), battingStrikeRate(), fours, sixes, highestScore, fifties, hundreds,
                    bowlingInnings, bowlingBalls, runsConceded, wickets, bowlingEconomy(),
                    bowlingAverage(), bowlingStrikeRate(), bestBowling(), fourWicketHauls, fiveWicketHauls
            );
        }

        PlayerSeasonStatsDto toSeasonDto(String season) {
            return new PlayerSeasonStatsDto(
                    season, matches, inningsBatted, runs, ballsFaced, notOuts(),
                    battingAverage(), battingStrikeRate(), highestScore,
                    wickets, bowlingBalls, runsConceded, bowlingEconomy(), bestBowling()
            );
        }
    }

    private record TeamAggregateRow(
            String format,
            String season,
            int matchesPlayed,
            int wins,
            int losses,
            int ties,
            int draws,
            int noResult,
            int battingFirstMatches,
            int battingFirstWins,
            int chasingMatches,
            int chasingWins,
            int tossWins,
            int totalRunsFor,
            int runsForMatches,
            int totalRunsAgainst,
            int runsAgainstMatches
    ) {
    }

    private static final class TeamStatsAccumulator {
        int matchesPlayed;
        int wins;
        int losses;
        int ties;
        int draws;
        int noResult;
        int battingFirstMatches;
        int battingFirstWins;
        int chasingMatches;
        int chasingWins;
        int tossWins;
        int totalRunsFor;
        int runsForMatches;
        int totalRunsAgainst;
        int runsAgainstMatches;

        void add(TeamAggregateRow r) {
            matchesPlayed += r.matchesPlayed();
            wins += r.wins();
            losses += r.losses();
            ties += r.ties();
            draws += r.draws();
            noResult += r.noResult();
            battingFirstMatches += r.battingFirstMatches();
            battingFirstWins += r.battingFirstWins();
            chasingMatches += r.chasingMatches();
            chasingWins += r.chasingWins();
            tossWins += r.tossWins();
            totalRunsFor += r.totalRunsFor();
            runsForMatches += r.runsForMatches();
            totalRunsAgainst += r.totalRunsAgainst();
            runsAgainstMatches += r.runsAgainstMatches();
        }

        Double winPercentage() {
            int decided = wins + losses + ties + draws;
            return decided > 0 ? round2((wins * 100.0) / decided) : null;
        }

        Double avgRunsFor() {
            return runsForMatches > 0 ? round2((double) totalRunsFor / runsForMatches) : null;
        }

        Double avgRunsAgainst() {
            return runsAgainstMatches > 0 ? round2((double) totalRunsAgainst / runsAgainstMatches) : null;
        }

        TeamFormatStatsDto toFormatDto(String format) {
            return new TeamFormatStatsDto(
                    format, matchesPlayed, wins, losses, ties, draws, noResult,
                    winPercentage(), avgRunsFor(), avgRunsAgainst()
            );
        }

        TeamSeasonStatsDto toSeasonDto(String season) {
            return new TeamSeasonStatsDto(
                    season, matchesPlayed, wins, losses, ties, draws, noResult, winPercentage()
            );
        }
    }

    public record SearchMatchHit(String matchId, String source, String title, String format, String statusText) {
    }

    public record SearchResponseDto(
            String query,
            List<SearchMatchHit> matches,
            List<PlayerCandidate> players,
            List<String> teams
    ) {
    }

    public record PlayerInningsScoreDto(int runs, String fixture, String format) {
    }

    public record PlayerFormatStatsDto(
            String format,
            int matches,
            int inningsBatted,
            int runs,
            int ballsFaced,
            int notOuts,
            Double average,
            double strikeRate,
            int fours,
            int sixes,
            int highestScore,
            int fifties,
            int hundreds,
            int bowlingInnings,
            int bowlingBalls,
            int runsConceded,
            int wickets,
            double bowlingEconomy,
            Double bowlingAverage,
            Double bowlingStrikeRate,
            String bestBowling,
            int fourWicketHauls,
            int fiveWicketHauls
    ) {
    }

    public record PlayerSeasonStatsDto(
            String season,
            int matches,
            int inningsBatted,
            int runs,
            int ballsFaced,
            int notOuts,
            Double average,
            double strikeRate,
            int highestScore,
            int wickets,
            int bowlingBalls,
            int runsConceded,
            double bowlingEconomy,
            String bestBowling
    ) {
    }

    public record PlayerProfileDto(
            String name,
            String roleSummary,
            boolean hasArchiveData,
            int matches,
            int runs,
            int ballsFaced,
            Double average,
            double strikeRate,
            int fours,
            int sixes,
            int highestScore,
            int wickets,
            double bowlingEconomy,
            List<PlayerInningsScoreDto> recentScores,
            String dataSource,
            UUID resolvedPlayerId,
            String canonicalName,
            String cricsheetPersonId,
            String status,
            String statusMessage,
            List<PlayerCandidate> ambiguousCandidates,
            int inningsBatted,
            int notOuts,
            int fifties,
            int hundreds,
            int bowlingInnings,
            int bowlingBalls,
            int runsConceded,
            Double bowlingAverage,
            Double bowlingStrikeRate,
            String bestBowling,
            int matchCount,
            List<PlayerFormatStatsDto> byFormat,
            List<PlayerSeasonStatsDto> bySeason,
            String attribution
    ) {
    }

    public record TeamFormatStatsDto(
            String format,
            int matches,
            int wins,
            int losses,
            int ties,
            int draws,
            int noResult,
            Double winPercentage,
            Double avgRunsFor,
            Double avgRunsAgainst
    ) {
    }

    public record TeamSeasonStatsDto(
            String season,
            int matches,
            int wins,
            int losses,
            int ties,
            int draws,
            int noResult,
            Double winPercentage
    ) {
    }

    public record TeamPlayerLeaderDto(
            String playerName,
            int matches,
            int primaryValue,
            double secondaryMetric
    ) {
    }

    public record TeamProfileDto(
            String name,
            String shortName,
            int wins,
            int losses,
            int noResult,
            List<String> recentForm,
            List<SearchMatchHit> fixtures,
            boolean hasArchiveData,
            int ties,
            int draws,
            int matchesPlayed,
            Double winPercentage,
            int battingFirstMatches,
            int battingFirstWins,
            int chasingMatches,
            int chasingWins,
            int tossWins,
            String formatFilter,
            String seasonFilter,
            String dataSource,
            String status,
            String statusMessage,
            String attribution,
            List<TeamFormatStatsDto> byFormat,
            List<TeamSeasonStatsDto> bySeason,
            List<TeamPlayerLeaderDto> topBatters,
            List<TeamPlayerLeaderDto> topBowlers,
            List<String> ambiguousTeamCandidates
    ) {
    }

    public record NotificationItemDto(
            String id,
            String title,
            String subtitle,
            String timeLabel,
            String type,
            String matchId
    ) {
    }

    public record UserPreferenceDto(
            @Size(max = 80) String clientId,
            @Size(max = 120) String displayName,
            @Email @Size(max = 160) String email,
            @Size(max = 25) List<@Size(max = 80) String> favoriteTeams,
            @Size(max = 25) List<@Size(max = 80) String> favoritePlayers,
            boolean notificationsEnabled,
            @Size(max = 32) String streamingQuality,
            boolean dataSaver
    ) {
    }
}
