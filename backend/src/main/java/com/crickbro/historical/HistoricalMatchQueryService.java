package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class HistoricalMatchQueryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final MatchRepository matchRepository;
    private final JdbcTemplate jdbcTemplate;

    public HistoricalMatchQueryService(MatchRepository matchRepository, JdbcTemplate jdbcTemplate) {
        this.matchRepository = matchRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public Page<HistoricalMatchItemDto> searchMatches(
            String rawQuery,
            String rawFormat,
            String rawTeam,
            String rawVenue,
            String rawCompetition,
            String rawSeason,
            LocalDate fromDate,
            LocalDate toDate,
            boolean superOverOnly,
            String rawOutcomeType,
            int page,
            int size
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate must not be after toDate");
        }

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        String queryLower = normalizeLower(rawQuery);
        MatchFormat formatEnum = parseOptionalFormat(rawFormat);
        String teamLower = normalizeLower(rawTeam);
        String venueLower = normalizeLower(rawVenue);
        String competitionLower = normalizeLower(rawCompetition);
        String seasonLower = normalizeLower(rawSeason);
        MatchOutcomeType outcomeEnum = parseOptionalOutcome(rawOutcomeType);

        Page<MatchEntity> matchesPage = matchRepository.findHistoricalPublicMatches(
                queryLower != null, queryLower != null ? queryLower : "",
                formatEnum != null, formatEnum != null ? formatEnum.name() : "",
                teamLower != null, teamLower != null ? teamLower : "",
                venueLower != null, venueLower != null ? venueLower : "",
                competitionLower != null, competitionLower != null ? competitionLower : "",
                seasonLower != null, seasonLower != null ? seasonLower : "",
                fromDate != null, fromDate != null ? fromDate : LocalDate.EPOCH,
                toDate != null, toDate != null ? toDate : LocalDate.EPOCH,
                outcomeEnum != null, outcomeEnum != null ? outcomeEnum.name() : "",
                superOverOnly,
                PageRequest.of(safePage, safeSize)
        );

        List<UUID> matchIds = matchesPage.getContent().stream().map(MatchEntity::getId).toList();
        if (matchIds.isEmpty()) {
            return matchesPage.map(m -> toDto(m, null, List.of(), 0));
        }

        Map<UUID, MatchExtraColumns> extraByMatch = loadExtraColumnsBatch(matchIds);
        Map<UUID, InningsAggregateBatch> inningsByMatch = loadInningsSummariesBatch(matchIds);

        return matchesPage.map(m -> {
            MatchExtraColumns extra = extraByMatch.get(m.getId());
            InningsAggregateBatch innAgg = inningsByMatch.get(m.getId());
            List<InningsScoreSummaryDto> summaries = innAgg != null ? List.copyOf(innAgg.summaries) : List.of();
            int soRounds = innAgg != null ? innAgg.superOverRoundSet.size() : 0;
            return toDto(m, extra, summaries, soRounds);
        });
    }

    private Map<UUID, MatchExtraColumns> loadExtraColumnsBatch(List<UUID> matchIds) {
        String placeholders = String.join(",", Collections.nCopies(matchIds.size(), "?"));
        String sql = """
                SELECT id, toss_winner_team, toss_decision, player_of_match
                FROM matches
                WHERE id IN (%s)
                """.formatted(placeholders);

        Map<UUID, MatchExtraColumns> map = new HashMap<>();
        jdbcTemplate.query(
                sql,
                rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    map.put(id, new MatchExtraColumns(
                            rs.getString("toss_winner_team"),
                            rs.getString("toss_decision"),
                            rs.getString("player_of_match")
                    ));
                },
                matchIds.toArray()
        );
        return map;
    }

    private Map<UUID, InningsAggregateBatch> loadInningsSummariesBatch(List<UUID> matchIds) {
        String placeholders = String.join(",", Collections.nCopies(matchIds.size(), "?"));
        String sql = """
                SELECT i.match_id,
                       i.innings_number,
                       i.batting_team,
                       i.declared,
                       i.is_super_over,
                       i.super_over_round,
                       COALESCE(SUM(be.total_runs), 0) AS total_runs,
                       COALESCE(SUM(CASE WHEN be.wicket AND (be.dismissal_type IS NULL OR be.dismissal_type <> 'RETIRED_HURT') THEN 1 ELSE 0 END), 0) AS wickets,
                       COALESCE(SUM(CASE WHEN be.legal_delivery THEN 1 ELSE 0 END), 0) AS legal_balls
                FROM innings i
                LEFT JOIN ball_events be
                  ON be.match_id = i.match_id
                 AND be.innings_number = i.innings_number
                 AND be.is_super_over = i.is_super_over
                 AND be.super_over_round = i.super_over_round
                WHERE i.match_id IN (%s)
                GROUP BY i.match_id, i.innings_number, i.batting_team, i.declared, i.is_super_over, i.super_over_round
                HAVING COUNT(be.id) > 0 OR i.is_super_over = TRUE
                ORDER BY i.match_id ASC, i.is_super_over ASC, i.super_over_round ASC, i.innings_number ASC
                """.formatted(placeholders);

        Map<UUID, InningsAggregateBatch> map = new HashMap<>();
        jdbcTemplate.query(
                sql,
                rs -> {
                    UUID matchId = rs.getObject("match_id", UUID.class);
                    InningsAggregateBatch batch = map.computeIfAbsent(matchId, ignored -> new InningsAggregateBatch());
                    boolean isSuperOver = rs.getBoolean("is_super_over");
                    int superOverRound = rs.getInt("super_over_round");
                    int legalBalls = rs.getInt("legal_balls");
                    if (isSuperOver && superOverRound > 0) {
                        batch.superOverRoundSet.add(superOverRound);
                    }
                    batch.summaries.add(new InningsScoreSummaryDto(
                            rs.getInt("innings_number"),
                            rs.getString("batting_team"),
                            rs.getInt("total_runs"),
                            rs.getInt("wickets"),
                            legalBalls,
                            formatOvers(legalBalls),
                            rs.getBoolean("declared"),
                            isSuperOver,
                            superOverRound
                    ));
                },
                matchIds.toArray()
        );
        return map;
    }

    private static HistoricalMatchItemDto toDto(
            MatchEntity m,
            MatchExtraColumns extra,
            List<InningsScoreSummaryDto> summaries,
            int superOverRounds
    ) {
        return new HistoricalMatchItemDto(
                m.getId(),
                m.getTeamA(),
                m.getTeamB(),
                m.getFormat(),
                m.getVenue(),
                m.getCompetition(),
                m.getSeason(),
                m.getMatchDate(),
                m.getOutcomeType(),
                m.getWinnerTeam(),
                m.getResultSummary(),
                extra != null ? extra.tossWinnerTeam : null,
                extra != null ? extra.tossDecision : null,
                extra != null ? extra.playerOfMatch : null,
                superOverRounds > 0,
                superOverRounds,
                summaries,
                m.getSource()
        );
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

    private static MatchOutcomeType parseOptionalOutcome(String rawOutcome) {
        if (rawOutcome == null || rawOutcome.isBlank() || "ALL".equalsIgnoreCase(rawOutcome.trim())) {
            return null;
        }
        try {
            return MatchOutcomeType.valueOf(rawOutcome.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported outcomeType filter: " + rawOutcome);
        }
    }

    private static String formatOvers(int legalBalls) {
        return (legalBalls / 6) + "." + (legalBalls % 6);
    }

    private record MatchExtraColumns(String tossWinnerTeam, String tossDecision, String playerOfMatch) {
    }

    private static class InningsAggregateBatch {
        final List<InningsScoreSummaryDto> summaries = new ArrayList<>();
        final Set<Integer> superOverRoundSet = new HashSet<>();
    }

    public record InningsScoreSummaryDto(
            int inningsNumber,
            String battingTeam,
            int runs,
            int wickets,
            int legalBalls,
            String overs,
            boolean declared,
            boolean superOver,
            int superOverRound
    ) {
    }

    public record HistoricalMatchItemDto(
            UUID matchId,
            String teamA,
            String teamB,
            MatchFormat format,
            String venue,
            String competition,
            String season,
            LocalDate matchDate,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            String resultSummary,
            String tossWinnerTeam,
            String tossDecision,
            String playerOfMatch,
            boolean hasSuperOver,
            int superOverRounds,
            List<InningsScoreSummaryDto> inningsSummaries,
            String dataSource
    ) {
    }
}
