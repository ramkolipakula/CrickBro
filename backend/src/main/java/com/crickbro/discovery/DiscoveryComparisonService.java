package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.historical.PlayerDirectoryService;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.historical.PlayerMatchupService.CompactMatchupSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class DiscoveryComparisonService {

    private final DiscoveryService discoveryService;
    private final PlayerMatchupService playerMatchupService;
    private final NamedParameterJdbcTemplate namedJdbc;

    public DiscoveryComparisonService(
            DiscoveryService discoveryService,
            PlayerMatchupService playerMatchupService,
            JdbcTemplate jdbcTemplate
    ) {
        this.discoveryService = discoveryService;
        this.playerMatchupService = playerMatchupService;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Transactional(readOnly = true)
    public PlayerComparisonDto comparePlayers(
            String playerA,
            String playerB,
            String rawMode,
            String formatFilter,
            String seasonFilter
    ) {
        String cleanA = playerA != null ? playerA.trim() : "";
        String cleanB = playerB != null ? playerB.trim() : "";
        if (cleanA.isEmpty() || cleanB.isEmpty()) {
            throw new IllegalArgumentException("Both playerA and playerB parameters are required");
        }

        String mode = parseMode(rawMode);
        MatchFormat parsedFormat = parseOptionalFormat(formatFilter);
        String cleanSeason = seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null;

        PlayerProfileDto profileA = discoveryService.getPlayerProfile(cleanA, formatFilter, seasonFilter);
        PlayerProfileDto profileB = discoveryService.getPlayerProfile(cleanB, formatFilter, seasonFilter);

        boolean sameResolvedId = profileA.resolvedPlayerId() != null
                && Objects.equals(profileA.resolvedPlayerId(), profileB.resolvedPlayerId());
        boolean sameRawName = PlayerDirectoryService.normalizeName(cleanA)
                .equals(PlayerDirectoryService.normalizeName(cleanB));
        if (sameResolvedId || (profileA.resolvedPlayerId() == null && profileB.resolvedPlayerId() == null && sameRawName)) {
            throw new IllegalArgumentException("Please select two distinct players to compare");
        }

        String status;
        String statusMessage;
        if ("AMBIGUOUS".equals(profileA.status()) || "AMBIGUOUS".equals(profileB.status())) {
            status = "AMBIGUOUS";
            statusMessage = "One or both player queries matched multiple archived players; select exact names.";
        } else if (!profileA.hasArchiveData() && !profileB.hasArchiveData()) {
            status = "INSUFFICIENT_DATA";
            statusMessage = "No canonical public archive data found for either player under the active filters.";
        } else if (!profileA.hasArchiveData() || !profileB.hasArchiveData()) {
            status = "PARTIAL_DATA";
            String missing = !profileA.hasArchiveData() ? profileA.name() : profileB.name();
            statusMessage = "No canonical public archive data recorded for " + missing + " under the active filters.";
        } else {
            status = "READY";
            statusMessage = "Canonical archive comparison across " + profileA.matches() + " vs " + profileB.matches() + " match(es).";
        }

        CompactMatchupSummary h2h = null;
        if ("READY".equals(status)) {
            String nameA = profileA.canonicalName() != null && !profileA.canonicalName().isBlank() ? profileA.canonicalName() : profileA.name();
            String nameB = profileB.canonicalName() != null && !profileB.canonicalName().isBlank() ? profileB.canonicalName() : profileB.name();
            h2h = findBestHeadToHead(nameA, nameB, parsedFormat, cleanSeason);
        }

        return new PlayerComparisonDto(
                profileA,
                profileB,
                mode,
                parsedFormat != null ? parsedFormat.name() : null,
                cleanSeason,
                status,
                statusMessage,
                h2h,
                (profileA.hasArchiveData() || profileB.hasArchiveData()) ? "CRICSHEET_ARCHIVE" : "NO_ARCHIVE_DATA",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    @Transactional(readOnly = true)
    public TeamComparisonDto compareTeams(
            String teamA,
            String teamB,
            String formatFilter,
            String seasonFilter
    ) {
        String cleanA = teamA != null ? teamA.trim() : "";
        String cleanB = teamB != null ? teamB.trim() : "";
        if (cleanA.isEmpty() || cleanB.isEmpty()) {
            throw new IllegalArgumentException("Both teamA and teamB parameters are required");
        }

        MatchFormat parsedFormat = parseOptionalFormat(formatFilter);
        String cleanSeason = seasonFilter != null && !seasonFilter.isBlank() ? seasonFilter.trim() : null;
        String seasonLower = cleanSeason != null ? cleanSeason.toLowerCase(Locale.ROOT) : null;

        TeamProfileDto profileA = discoveryService.getTeamProfile(cleanA, formatFilter, seasonFilter);
        TeamProfileDto profileB = discoveryService.getTeamProfile(cleanB, formatFilter, seasonFilter);

        if ("AMBIGUOUS".equals(profileA.status()) || "AMBIGUOUS".equals(profileB.status())) {
            if (cleanA.equalsIgnoreCase(cleanB)) {
                throw new IllegalArgumentException("Please select two distinct teams to compare");
            }
            TeamHeadToHeadDto emptyH2h = new TeamHeadToHeadDto(0, 0, 0, 0, 0, 0,
                    "Ambiguous team short name; select full canonical team names.", List.of());
            return new TeamComparisonDto(
                    profileA, profileB, emptyH2h,
                    parsedFormat != null ? parsedFormat.name() : null, cleanSeason, List.of(),
                    "AMBIGUOUS",
                    "One or both team short names matched multiple archived teams; query by full team name.",
                    "NO_ARCHIVE_DATA", PlayerMatchupService.CRICSHEET_ATTRIBUTION
            );
        }

        if (profileA.name().trim().equalsIgnoreCase(profileB.name().trim())) {
            throw new IllegalArgumentException("Please select two distinct teams to compare");
        }

        String teamALower = profileA.name().trim().toLowerCase(Locale.ROOT);
        String teamBLower = profileB.name().trim().toLowerCase(Locale.ROOT);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("teamALower", teamALower)
                .addValue("teamBLower", teamBLower)
                .addValue("hasFormat", parsedFormat != null)
                .addValue("format", parsedFormat != null ? parsedFormat.name() : "")
                .addValue("hasSeason", seasonLower != null)
                .addValue("season", seasonLower != null ? seasonLower : "");

        String h2hAggSql = """
                SELECT
                    m.format,
                    COUNT(*) AS total_matches,
                    SUM(CASE WHEN m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) = :teamALower THEN 1 ELSE 0 END) AS team_a_wins,
                    SUM(CASE WHEN m.outcome_type = 'WIN' AND LOWER(TRIM(COALESCE(m.winner_team, ''))) = :teamBLower THEN 1 ELSE 0 END) AS team_b_wins,
                    SUM(CASE WHEN m.outcome_type = 'TIE' THEN 1 ELSE 0 END) AS ties,
                    SUM(CASE WHEN m.outcome_type = 'DRAW' THEN 1 ELSE 0 END) AS draws,
                    SUM(CASE WHEN m.outcome_type = 'NO_RESULT' THEN 1 ELSE 0 END) AS no_result
                FROM matches m
                LEFT JOIN seasons s ON m.season_id = s.id
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND (
                        (LOWER(TRIM(m.team_a)) = :teamALower AND LOWER(TRIM(m.team_b)) = :teamBLower)
                     OR (LOWER(TRIM(m.team_a)) = :teamBLower AND LOWER(TRIM(m.team_b)) = :teamALower)
                  )
                  AND (:hasFormat = FALSE OR m.format = :format)
                  AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                GROUP BY m.format
                """;

        List<TeamH2hFormatRow> h2hRows = namedJdbc.query(h2hAggSql, params, (rs, rn) -> new TeamH2hFormatRow(
                rs.getString("format"),
                rs.getInt("total_matches"),
                rs.getInt("team_a_wins"),
                rs.getInt("team_b_wins"),
                rs.getInt("ties"),
                rs.getInt("draws"),
                rs.getInt("no_result")
        ));

        int totalH2h = 0;
        int teamAWins = 0;
        int teamBWins = 0;
        int ties = 0;
        int draws = 0;
        int noResult = 0;
        Map<String, TeamH2hFormatRow> byFormatMap = new LinkedHashMap<>();
        for (TeamH2hFormatRow r : h2hRows) {
            totalH2h += r.totalMatches();
            teamAWins += r.teamAWins();
            teamBWins += r.teamBWins();
            ties += r.ties();
            draws += r.draws();
            noResult += r.noResult();
            byFormatMap.put(r.format(), r);
        }

        List<TeamH2hFormatRow> byFormat = byFormatMap.values().stream()
                .sorted(Comparator.comparing(r -> formatOrder(r.format())))
                .toList();

        String recentMeetingsSql = """
                SELECT
                    m.id,
                    m.match_date,
                    m.format,
                    COALESCE(NULLIF(TRIM(c.name), ''), m.competition) AS competition,
                    COALESCE(NULLIF(TRIM(s.label), ''), m.season) AS season,
                    m.venue,
                    m.team_a,
                    m.team_b,
                    m.outcome_type,
                    m.winner_team,
                    m.result_summary
                FROM matches m
                LEFT JOIN competitions c ON m.competition_id = c.id
                LEFT JOIN seasons s ON m.season_id = s.id
                WHERE m.canonical_archive = TRUE
                  AND m.visibility = 'PUBLIC'
                  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
                  AND (
                        (LOWER(TRIM(m.team_a)) = :teamALower AND LOWER(TRIM(m.team_b)) = :teamBLower)
                     OR (LOWER(TRIM(m.team_a)) = :teamBLower AND LOWER(TRIM(m.team_b)) = :teamALower)
                  )
                  AND (:hasFormat = FALSE OR m.format = :format)
                  AND (:hasSeason = FALSE OR LOWER(COALESCE(NULLIF(TRIM(s.label), ''), NULLIF(TRIM(m.season), ''), '')) = :season)
                ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC, m.id DESC
                LIMIT 10
                """;

        List<TeamMeetingSummaryDto> recentMeetings = namedJdbc.query(recentMeetingsSql, params, (rs, rn) -> new TeamMeetingSummaryDto(
                rs.getObject("id", UUID.class),
                toLocalDate(rs.getObject("match_date")),
                rs.getString("format"),
                rs.getString("competition"),
                rs.getString("season"),
                rs.getString("venue"),
                rs.getString("team_a"),
                rs.getString("team_b"),
                rs.getString("outcome_type"),
                rs.getString("winner_team"),
                rs.getString("result_summary")
        ));

        String h2hSummaryText = totalH2h == 0
                ? "No canonical archived head-to-head matches recorded between " + profileA.name() + " and " + profileB.name() + "."
                : profileA.name() + " " + teamAWins + " – " + teamBWins + " " + profileB.name()
                + ((ties + draws + noResult) > 0 ? " (" + (ties + draws + noResult) + " tie/draw/NR)" : "");

        TeamHeadToHeadDto headToHead = new TeamHeadToHeadDto(
                totalH2h, teamAWins, teamBWins, ties, draws, noResult, h2hSummaryText, byFormat
        );

        String status;
        String statusMessage;
        if (!profileA.hasArchiveData() && !profileB.hasArchiveData()) {
            status = "INSUFFICIENT_DATA";
            statusMessage = "No canonical public archive matches recorded for either team under the active filters.";
        } else if (!profileA.hasArchiveData() || !profileB.hasArchiveData()) {
            status = "PARTIAL_DATA";
            String missing = !profileA.hasArchiveData() ? profileA.name() : profileB.name();
            statusMessage = "No canonical public archive matches recorded for " + missing + " under the active filters.";
        } else {
            status = "READY";
            statusMessage = h2hSummaryText;
        }

        return new TeamComparisonDto(
                profileA,
                profileB,
                headToHead,
                parsedFormat != null ? parsedFormat.name() : null,
                cleanSeason,
                recentMeetings,
                status,
                statusMessage,
                (profileA.hasArchiveData() || profileB.hasArchiveData()) ? "CRICSHEET_ARCHIVE" : "NO_ARCHIVE_DATA",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private CompactMatchupSummary findBestHeadToHead(String nameA, String nameB, MatchFormat format, String season) {
        Optional<CompactMatchupSummary> aVsB = playerMatchupService.summarizeActivePair(nameA, nameB, format, season);
        Optional<CompactMatchupSummary> bVsA = playerMatchupService.summarizeActivePair(nameB, nameA, format, season);
        CompactMatchupSummary first = aVsB.filter(CompactMatchupSummary::hasHistoricalData).orElse(null);
        CompactMatchupSummary second = bVsA.filter(CompactMatchupSummary::hasHistoricalData).orElse(null);
        if (first != null && second != null) {
            return first.ballsFaced() >= second.ballsFaced() ? first : second;
        }
        return first != null ? first : second;
    }

    private static String parseMode(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) {
            return "ALL";
        }
        String norm = rawMode.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "ALL", "BATTING", "BOWLING" -> norm;
            default -> throw new IllegalArgumentException("Unsupported comparison mode: " + rawMode);
        };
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

    private static int formatOrder(String format) {
        return switch (format != null ? format.toUpperCase(Locale.ROOT) : "") {
            case "T20" -> 0;
            case "ODI" -> 1;
            case "TEST" -> 2;
            default -> 3;
        };
    }

    private static LocalDate toLocalDate(Object val) {
        if (val instanceof LocalDate ld) return ld;
        if (val instanceof java.sql.Date sqlDate) return sqlDate.toLocalDate();
        return null;
    }

    public record PlayerComparisonDto(
            PlayerProfileDto playerA,
            PlayerProfileDto playerB,
            String mode,
            String formatFilter,
            String seasonFilter,
            String status,
            String statusMessage,
            CompactMatchupSummary headToHeadMatchup,
            String dataSource,
            String attribution
    ) {
    }

    public record TeamH2hFormatRow(
            String format,
            int totalMatches,
            int teamAWins,
            int teamBWins,
            int ties,
            int draws,
            int noResult
    ) {
    }

    public record TeamHeadToHeadDto(
            int totalMatches,
            int teamAWins,
            int teamBWins,
            int ties,
            int draws,
            int noResult,
            String summary,
            List<TeamH2hFormatRow> byFormat
    ) {
    }

    public record TeamMeetingSummaryDto(
            UUID matchId,
            LocalDate matchDate,
            String format,
            String competition,
            String season,
            String venue,
            String teamA,
            String teamB,
            String outcomeType,
            String winnerTeam,
            String resultSummary
    ) {
    }

    public record TeamComparisonDto(
            TeamProfileDto teamA,
            TeamProfileDto teamB,
            TeamHeadToHeadDto headToHead,
            String formatFilter,
            String seasonFilter,
            List<TeamMeetingSummaryDto> recentMeetings,
            String status,
            String statusMessage,
            String dataSource,
            String attribution
    ) {
    }
}
