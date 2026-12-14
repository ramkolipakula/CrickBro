package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class VenueAnalyticsService {

    public static final int EARLY_DESCRIPTIVE_THRESHOLD = 5;
    public static final int COMPARATIVE_THRESHOLD = 15;
    private static final String PACE_SPIN_NOTE =
            "Bowling style (pace/spin) metadata is not stored in canonical V1-V9 schema.";

    private final NamedParameterJdbcTemplate namedJdbc;

    @Autowired
    public VenueAnalyticsService(@Autowired(required = false) NamedParameterJdbcTemplate namedJdbc) {
        this.namedJdbc = namedJdbc;
    }

    @Transactional(readOnly = true)
    public VenueDirectoryPage listVenues(String query, String rawFormat, int page, int size) {
        int safePage = Math.max(0, Math.min(page, 100));
        int safeSize = Math.max(1, Math.min(size, 50));
        MatchFormat fmt = parseFormat(rawFormat);

        if (namedJdbc == null) {
            return new VenueDirectoryPage(List.of(), safePage, safeSize, 0L, 0);
        }

        StringBuilder where = new StringBuilder("""
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (fmt != null) {
            where.append(" AND m.format = :format");
            params.addValue("format", fmt.name());
        }
        if (query != null && !query.isBlank()) {
            where.append(" AND (LOWER(v.name) LIKE :q OR LOWER(COALESCE(v.city, '')) LIKE :q OR LOWER(COALESCE(v.country, '')) LIKE :q)");
            params.addValue("q", "%" + query.trim().toLowerCase(Locale.ROOT) + "%");
        }

        String countSql = """
                SELECT COUNT(DISTINCT v.id)
                FROM venues v
                JOIN matches m ON m.venue_id = v.id
                """ + where;
        Long total = namedJdbc.queryForObject(countSql, params, Long.class);
        long totalElements = total != null ? total : 0L;
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);

        params.addValue("limit", safeSize);
        params.addValue("offset", safePage * safeSize);

        String listSql = """
                SELECT
                    v.id,
                    v.name,
                    v.normalized_name,
                    v.city,
                    v.country,
                    COUNT(m.id) AS matches_count,
                    MAX(m.match_date) AS latest_match_date
                FROM venues v
                JOIN matches m ON m.venue_id = v.id
                """ + where + """
                GROUP BY v.id, v.name, v.normalized_name, v.city, v.country
                ORDER BY matches_count DESC, v.name ASC
                LIMIT :limit OFFSET :offset
                """;

        List<VenueDirectoryItem> items = namedJdbc.query(listSql, params, (rs, rowNum) -> new VenueDirectoryItem(
                rs.getObject("id", UUID.class).toString(),
                rs.getString("name"),
                rs.getString("normalized_name"),
                rs.getString("city"),
                rs.getString("country"),
                rs.getInt("matches_count"),
                rs.getObject("latest_match_date", LocalDate.class)
        ));

        return new VenueDirectoryPage(items, safePage, safeSize, totalElements, totalPages);
    }

    @Transactional(readOnly = true)
    public VenueAnalyticsReport getVenueAnalytics(
            String venueKey,
            String rawFormat,
            String season,
            int matchLimit
    ) {
        if (venueKey == null || venueKey.isBlank()) {
            throw new IllegalArgumentException("venueKey is required");
        }
        MatchFormat fmt = parseFormat(rawFormat);
        int safeLimit = Math.max(1, Math.min(matchLimit, 25));

        if (namedJdbc == null) {
            return insufficientReport(null, venueKey.trim(), null, null, "Database unavailable.");
        }

        List<VenueRow> candidates = resolveVenueExact(venueKey.trim());
        if (candidates.isEmpty()) {
            return insufficientReport(null, venueKey.trim(), null, null,
                    "No canonical venue matched exact key \"" + venueKey.trim() + "\".");
        }
        if (candidates.size() > 1) {
            List<VenueCandidateDto> ambig = candidates.stream()
                    .map(c -> new VenueCandidateDto(c.id().toString(), c.name(), c.city(), c.country()))
                    .toList();
            return new VenueAnalyticsReport(
                    null, venueKey.trim(), null, null,
                    "AMBIGUOUS",
                    "Multiple canonical venues matched \"" + venueKey.trim() + "\". Select an exact venue.",
                    EARLY_DESCRIPTIVE_THRESHOLD, COMPARATIVE_THRESHOLD,
                    0, 0, 0, "0 matches",
                    null, null, null, null,
                    0, 0, 0, 0, 0,
                    null,
                    "Ambiguous venue identity",
                    false, PACE_SPIN_NOTE,
                    List.of(), List.of(), List.of(), List.of(), List.of(),
                    ambig,
                    "NO_ARCHIVE_DATA",
                    PlayerMatchupService.CRICSHEET_ATTRIBUTION
            );
        }

        VenueRow venue = candidates.get(0);
        StringBuilder where = new StringBuilder("""
                WHERE m.venue_id = :venueId
                  AND m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                """);
        MapSqlParameterSource params = new MapSqlParameterSource("venueId", venue.id());
        if (fmt != null) {
            where.append(" AND m.format = :format");
            params.addValue("format", fmt.name());
        }
        if (season != null && !season.isBlank() && !"ALL".equalsIgnoreCase(season.trim())) {
            where.append(" AND LOWER(TRIM(COALESCE(m.season, ''))) = :season");
            params.addValue("season", season.trim().toLowerCase(Locale.ROOT));
        }

        String summarySql = """
                SELECT
                    COUNT(m.id) AS matches_evaluated,
                    COUNT(CASE WHEN m.outcome_type = 'WIN' THEN 1 END) AS decided_matches,
                    COUNT(CASE WHEN m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) = LOWER(TRIM(m.batting_first_team)) THEN 1 END) AS bat_first_wins,
                    COUNT(CASE WHEN m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) <> LOWER(TRIM(COALESCE(m.batting_first_team, ''))) THEN 1 END) AS chasing_wins,
                    COUNT(CASE WHEN m.outcome_type = 'TIE' THEN 1 END) AS ties,
                    COUNT(CASE WHEN m.outcome_type = 'DRAW' THEN 1 END) AS draws,
                    COUNT(CASE WHEN m.outcome_type = 'NO_RESULT' THEN 1 END) AS no_results,
                    COUNT(CASE WHEN m.toss_winner_team IS NOT NULL AND m.toss_decision IS NOT NULL THEN 1 END) AS toss_meta_count,
                    COUNT(CASE WHEN m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) = LOWER(TRIM(COALESCE(m.toss_winner_team, ''))) THEN 1 END) AS toss_wins_converted,
                    COUNT(CASE WHEN LOWER(TRIM(COALESCE(m.toss_decision, ''))) = 'bat' THEN 1 END) AS bat_after_toss,
                    COUNT(CASE WHEN LOWER(TRIM(COALESCE(m.toss_decision, ''))) = 'field' THEN 1 END) AS field_after_toss,
                    COUNT(CASE WHEN LOWER(TRIM(COALESCE(m.toss_decision, ''))) = 'bat' AND m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) = LOWER(TRIM(COALESCE(m.toss_winner_team, ''))) THEN 1 END) AS bat_after_toss_wins,
                    COUNT(CASE WHEN LOWER(TRIM(COALESCE(m.toss_decision, ''))) = 'field' AND m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) = LOWER(TRIM(COALESCE(m.toss_winner_team, ''))) THEN 1 END) AS field_after_toss_wins
                FROM matches m
                """ + where;

        SummaryRow sum = namedJdbc.queryForObject(summarySql, params, (rs, rowNum) -> new SummaryRow(
                rs.getInt("matches_evaluated"),
                rs.getInt("decided_matches"),
                rs.getInt("bat_first_wins"),
                rs.getInt("chasing_wins"),
                rs.getInt("ties"),
                rs.getInt("draws"),
                rs.getInt("no_results"),
                rs.getInt("toss_meta_count"),
                rs.getInt("toss_wins_converted"),
                rs.getInt("bat_after_toss"),
                rs.getInt("field_after_toss"),
                rs.getInt("bat_after_toss_wins"),
                rs.getInt("field_after_toss_wins")
        ));

        if (sum == null || sum.matchesEvaluated() == 0) {
            return insufficientReport(venue.id().toString(), venue.name(), venue.city(), venue.country(),
                    "No canonical public archive matches recorded at " + venue.name() + ".");
        }

        String inningsSql = """
                WITH inn_totals AS (
                    SELECT
                        m.id AS match_id,
                        b.innings_number,
                        SUM(b.total_runs) AS total_runs
                    FROM matches m
                    JOIN ball_events b ON b.match_id = m.id AND b.is_super_over = FALSE
                    """ + where + """
                    GROUP BY m.id, b.innings_number
                )
                SELECT
                    ROUND(AVG(CASE WHEN innings_number = 1 THEN total_runs END)::numeric, 1) AS avg_first,
                    ROUND(AVG(CASE WHEN innings_number = 2 THEN total_runs END)::numeric, 1) AS avg_second,
                    MAX(total_runs) AS highest_total,
                    MIN(total_runs) AS lowest_total
                FROM inn_totals
                """;

        InningsStats innStats = namedJdbc.queryForObject(inningsSql, params, (rs, rowNum) -> new InningsStats(
                getNullableDouble(rs, "avg_first"),
                getNullableDouble(rs, "avg_second"),
                getNullableInt(rs, "highest_total"),
                getNullableInt(rs, "lowest_total")
        ));

        String status;
        String statusMessage;
        String characterLabel;
        if (sum.decidedMatches() < EARLY_DESCRIPTIVE_THRESHOLD) {
            status = "INSUFFICIENT_DATA";
            statusMessage = "Only " + sum.decidedMatches() + " decided match(es) at " + venue.name()
                    + " (minimum " + EARLY_DESCRIPTIVE_THRESHOLD + " required for descriptive trends).";
            characterLabel = "Insufficient sample for venue tendency claim";
        } else if (sum.decidedMatches() < COMPARATIVE_THRESHOLD) {
            status = "PARTIAL_DATA";
            statusMessage = "Early descriptive sample (" + sum.decidedMatches() + " decided matches; "
                    + COMPARATIVE_THRESHOLD + "+ required for comparative venue claims).";
            characterLabel = "Early descriptive sample only (< " + COMPARATIVE_THRESHOLD + " decided matches)";
        } else {
            status = "READY";
            statusMessage = "Aggregated across " + sum.matchesEvaluated() + " canonical archived match(es).";
            if (sum.batFirstWins() > sum.chasingWins() + 2) {
                characterLabel = "Batting-first leaning";
            } else if (sum.chasingWins() > sum.batFirstWins() + 2) {
                characterLabel = "Chasing-leaning";
            } else {
                characterLabel = "Balanced";
            }
        }

        String topBattersSql = """
                SELECT
                    COALESCE(NULLIF(TRIM(MAX(p.display_name)), ''), MIN(b.batter)) AS player_name,
                    SUM(b.batter_runs) AS runs,
                    COUNT(DISTINCT m.id) AS matches_count
                FROM matches m
                JOIN ball_events b ON b.match_id = m.id AND b.is_super_over = FALSE
                LEFT JOIN players p ON p.id = b.batter_player_id
                """ + where + """
                GROUP BY COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.batter)))
                ORDER BY runs DESC, player_name ASC
                LIMIT 5
                """;
        List<VenueLeaderDto> topBatters = namedJdbc.query(topBattersSql, params, (rs, rowNum) ->
                new VenueLeaderDto(rs.getString("player_name"), rs.getInt("runs"), rs.getInt("matches_count")));

        String topBowlersSql = """
                SELECT
                    COALESCE(NULLIF(TRIM(MAX(p.display_name)), ''), MIN(b.bowler)) AS player_name,
                    SUM(CASE WHEN b.wicket AND COALESCE(b.dismissal_type, '') NOT IN ('RUN_OUT', 'RETIRED_HURT', 'RETIRED_OUT', 'OBSTRUCTING_THE_FIELD') THEN 1 ELSE 0 END) AS wickets,
                    COUNT(DISTINCT m.id) AS matches_count
                FROM matches m
                JOIN ball_events b ON b.match_id = m.id AND b.is_super_over = FALSE
                LEFT JOIN players p ON p.id = b.bowler_player_id
                """ + where + """
                GROUP BY COALESCE(p.id::text, 'LEGACY:' || LOWER(TRIM(b.bowler)))
                HAVING SUM(CASE WHEN b.wicket AND COALESCE(b.dismissal_type, '') NOT IN ('RUN_OUT', 'RETIRED_HURT', 'RETIRED_OUT', 'OBSTRUCTING_THE_FIELD') THEN 1 ELSE 0 END) > 0
                ORDER BY wickets DESC, player_name ASC
                LIMIT 5
                """;
        List<VenueLeaderDto> topBowlers = namedJdbc.query(topBowlersSql, params, (rs, rowNum) ->
                new VenueLeaderDto(rs.getString("player_name"), rs.getInt("wickets"), rs.getInt("matches_count")));

        String formatSql = """
                SELECT m.format, COUNT(m.id) AS matches_count
                FROM matches m
                """ + where + """
                GROUP BY m.format
                ORDER BY matches_count DESC
                """;
        List<VenueFormatSplitDto> byFormat = namedJdbc.query(formatSql, params, (rs, rowNum) ->
                new VenueFormatSplitDto(rs.getString("format"), rs.getInt("matches_count")));

        String seasonSql = """
                SELECT COALESCE(m.season, 'Unknown') AS season_label, COUNT(m.id) AS matches_count
                FROM matches m
                """ + where + """
                GROUP BY COALESCE(m.season, 'Unknown')
                ORDER BY season_label DESC
                LIMIT 10
                """;
        List<VenueSeasonSplitDto> bySeason = namedJdbc.query(seasonSql, params, (rs, rowNum) ->
                new VenueSeasonSplitDto(rs.getString("season_label"), rs.getInt("matches_count")));

        params.addValue("matchLimit", safeLimit);
        String recentSql = """
                SELECT m.id, m.format, m.match_date, m.team_a, m.team_b, m.outcome_type, m.winner_team, m.result_summary
                FROM matches m
                """ + where + """
                ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC
                LIMIT :matchLimit
                """;
        List<VenueMatchSummaryDto> recentMatches = namedJdbc.query(recentSql, params, (rs, rowNum) ->
                new VenueMatchSummaryDto(
                        rs.getObject("id", UUID.class).toString(),
                        rs.getString("format"),
                        rs.getObject("match_date", LocalDate.class),
                        rs.getString("team_a"),
                        rs.getString("team_b"),
                        rs.getString("outcome_type"),
                        rs.getString("winner_team"),
                        rs.getString("result_summary")
                ));

        return new VenueAnalyticsReport(
                venue.id().toString(),
                venue.name(),
                venue.city(),
                venue.country(),
                status,
                statusMessage,
                EARLY_DESCRIPTIVE_THRESHOLD,
                COMPARATIVE_THRESHOLD,
                sum.matchesEvaluated(),
                sum.decidedMatches(),
                sum.ties() + sum.draws(),
                sum.decidedMatches() + " WIN-decided of " + sum.matchesEvaluated() + " archived match(es) (" + (sum.ties() + sum.draws()) + " tie/draw excluded)",
                innStats != null ? innStats.avgFirst() : null,
                innStats != null ? innStats.avgSecond() : null,
                innStats != null ? innStats.highest() : null,
                innStats != null ? innStats.lowest() : null,
                sum.batFirstWins(),
                sum.chasingWins(),
                sum.ties(),
                sum.draws(),
                sum.noResults(),
                new TossImpactDto(
                        sum.tossWinsConverted(),
                        sum.tossMetaCount(),
                        sum.batAfterToss(),
                        sum.fieldAfterToss(),
                        sum.batAfterTossWins(),
                        sum.fieldAfterTossWins()
                ),
                characterLabel,
                false,
                PACE_SPIN_NOTE,
                topBatters,
                topBowlers,
                byFormat,
                bySeason,
                recentMatches,
                List.of(),
                "CRICSHEET_ARCHIVE",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private List<VenueRow> resolveVenueExact(String key) {
        try {
            UUID id = UUID.fromString(key);
            return namedJdbc.query(
                    "SELECT id, name, city, country FROM venues WHERE id = :id",
                    new MapSqlParameterSource("id", id),
                    (rs, rowNum) -> new VenueRow(
                            rs.getObject("id", UUID.class),
                            rs.getString("name"),
                            rs.getString("city"),
                            rs.getString("country")
                    )
            );
        } catch (IllegalArgumentException ignored) {
            String norm = key.toLowerCase(Locale.ROOT);
            return namedJdbc.query(
                    """
                    SELECT id, name, city, country
                    FROM venues
                    WHERE LOWER(TRIM(normalized_name)) = :norm
                       OR LOWER(TRIM(name)) = :norm
                    ORDER BY name ASC
                    LIMIT 5
                    """,
                    new MapSqlParameterSource("norm", norm),
                    (rs, rowNum) -> new VenueRow(
                            rs.getObject("id", UUID.class),
                            rs.getString("name"),
                            rs.getString("city"),
                            rs.getString("country")
                    )
            );
        }
    }

    private VenueAnalyticsReport insufficientReport(String id, String name, String city, String country, String message) {
        return new VenueAnalyticsReport(
                id, name, city, country,
                "INSUFFICIENT_DATA",
                message,
                EARLY_DESCRIPTIVE_THRESHOLD, COMPARATIVE_THRESHOLD,
                0, 0, 0, "0 matches",
                null, null, null, null,
                0, 0, 0, 0, 0,
                null,
                "Insufficient sample for venue tendency claim",
                false, PACE_SPIN_NOTE,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                "NO_ARCHIVE_DATA",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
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

    private static Double getNullableDouble(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        double v = rs.getDouble(col);
        return rs.wasNull() ? null : v;
    }

    private static Integer getNullableInt(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private record VenueRow(UUID id, String name, String city, String country) {}
    private record SummaryRow(
            int matchesEvaluated, int decidedMatches, int batFirstWins, int chasingWins,
            int ties, int draws, int noResults, int tossMetaCount, int tossWinsConverted,
            int batAfterToss, int fieldAfterToss, int batAfterTossWins, int fieldAfterTossWins) {}
    private record InningsStats(Double avgFirst, Double avgSecond, Integer highest, Integer lowest) {}

    public record VenueDirectoryItem(
            String venueId,
            String name,
            String normalizedName,
            String city,
            String country,
            int matchesCount,
            LocalDate latestMatchDate
    ) {}

    public record VenueDirectoryPage(
            List<VenueDirectoryItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    public record VenueCandidateDto(String venueId, String name, String city, String country) {}
    public record TossImpactDto(
            int tossWinsConverted,
            int tossTotalWithMetadata,
            int batFirstAfterTossCount,
            int fieldFirstAfterTossCount,
            int batFirstAfterTossWins,
            int fieldFirstAfterTossWins
    ) {}
    public record VenueLeaderDto(String playerName, int primaryValue, int matches) {}
    public record VenueFormatSplitDto(String format, int matchesCount) {}
    public record VenueSeasonSplitDto(String season, int matchesCount) {}
    public record VenueMatchSummaryDto(
            String matchId, String format, LocalDate matchDate, String teamA, String teamB,
            String outcomeType, String winnerTeam, String resultSummary
    ) {}

    public record VenueAnalyticsReport(
            String venueId,
            String name,
            String city,
            String country,
            String status,
            String statusMessage,
            int earlyDescriptiveThreshold,
            int comparativeThreshold,
            int matchesEvaluated,
            int decidedMatches,
            int completedNonDecidedMatches,
            String coverageSummary,
            Double avgFirstInningsScore,
            Double avgSecondInningsScore,
            Integer highestTeamTotal,
            Integer lowestTeamTotal,
            int battingFirstWins,
            int chasingWins,
            int ties,
            int draws,
            int noResults,
            TossImpactDto tossImpact,
            String venueCharacterLabel,
            boolean paceVsSpinAvailable,
            String paceVsSpinNote,
            List<VenueLeaderDto> topBatters,
            List<VenueLeaderDto> topBowlers,
            List<VenueFormatSplitDto> byFormat,
            List<VenueSeasonSplitDto> bySeason,
            List<VenueMatchSummaryDto> recentMatches,
            List<VenueCandidateDto> ambiguousVenueCandidates,
            String dataSource,
            String attribution
    ) {}
}
