package com.crickbro.analytics;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBallEntry;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.MatchState;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.service.MatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class PhaseAnalyticsService {

    private static final String TEST_SESSION_NOTE =
            "Test day/session boundaries are not stored in canonical V1-V9 ball_events; "
                    + "displaying configurable analytical over buckets without inferring sessions or official new-ball events.";

    private final NamedParameterJdbcTemplate namedJdbc;
    private final MatchService matchService;
    private final CricketDataCacheService liveCacheService;
    private final PhaseAnalyticsProperties properties;

    @Autowired
    public PhaseAnalyticsService(
            @Autowired(required = false) NamedParameterJdbcTemplate namedJdbc,
            MatchService matchService,
            CricketDataCacheService liveCacheService,
            PhaseAnalyticsProperties properties
    ) {
        this.namedJdbc = namedJdbc;
        this.matchService = matchService;
        this.liveCacheService = liveCacheService;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public PhaseAnalyticsReport analyzeArchive(
            String rawFormat,
            String season,
            String team,
            String player,
            LocalDate fromDate,
            LocalDate toDate,
            Integer ppEndOverOverride,
            Integer middleEndOverOverride
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate must not be after toDate");
        }
        MatchFormat fmt = parseFormat(rawFormat);
        PhaseBounds bounds = resolveBounds(fmt, ppEndOverOverride, middleEndOverOverride);

        if (namedJdbc == null) {
            return emptyArchiveReport("Database connection unavailable.", fmt, bounds);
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
        if (season != null && !season.isBlank() && !"ALL".equalsIgnoreCase(season.trim())) {
            where.append(" AND LOWER(TRIM(COALESCE(m.season, ''))) = :season");
            params.addValue("season", season.trim().toLowerCase(Locale.ROOT));
        }
        if (team != null && !team.isBlank()) {
            where.append(" AND (LOWER(TRIM(m.team_a)) = :team OR LOWER(TRIM(m.team_b)) = :team)");
            params.addValue("team", team.trim().toLowerCase(Locale.ROOT));
        }
        if (player != null && !player.isBlank()) {
            where.append("""
                     AND EXISTS (
                         SELECT 1 FROM ball_events bp
                         WHERE bp.match_id = m.id
                           AND (LOWER(TRIM(bp.batter)) = :player OR LOWER(TRIM(bp.bowler)) = :player)
                     )
                    """);
            params.addValue("player", player.trim().toLowerCase(Locale.ROOT));
        }
        if (fromDate != null) {
            where.append(" AND m.match_date >= :fromDate");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            where.append(" AND m.match_date <= :toDate");
            params.addValue("toDate", toDate);
        }

        params.addValue("ppEnd", bounds.firstEnd());
        params.addValue("midEnd", bounds.secondEnd());

        String phaseCase = """
                CASE
                    WHEN m.format = 'TEST' AND b.innings_number = 4 THEN 'TEST_FOURTH_INNINGS'
                    WHEN m.format = 'TEST' AND b.over_number <= :ppEnd THEN 'OPENING_SPELL'
                    WHEN m.format = 'TEST' AND b.over_number <= :midEnd THEN 'MIDDLE_OVERS'
                    WHEN m.format = 'TEST' THEN 'LATE_OVERS'
                    WHEN b.over_number <= :ppEnd THEN 'POWERPLAY'
                    WHEN b.over_number <= :midEnd THEN 'MIDDLE'
                    ELSE 'DEATH'
                END
                """;

        String sql = """
                WITH bounded_matches AS (
                    SELECT m.id, m.format
                    FROM matches m
                """ + where + """
                    ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC
                    LIMIT 250
                )
                SELECT
                    (SELECT COUNT(*) FROM bounded_matches) AS bounded_matches_count,
                    """ + phaseCase + """
                    AS phase_code,
                    COUNT(DISTINCT m.id) AS matches_count,
                    COUNT(DISTINCT (m.id::text || ':' || b.innings_number::text)) AS innings_count,
                    COALESCE(SUM(b.total_runs), 0) AS runs,
                    COALESCE(SUM(CASE WHEN b.wicket AND (b.dismissal_type IS NULL OR b.dismissal_type <> 'RETIRED_HURT') THEN 1 ELSE 0 END), 0) AS wickets,
                    COALESCE(SUM(CASE WHEN b.legal_delivery THEN 1 ELSE 0 END), 0) AS legal_balls,
                    COALESCE(SUM(CASE WHEN b.legal_delivery OR b.extra_type = 'NO_BALL' THEN 1 ELSE 0 END), 0) AS balls_faced,
                    COALESCE(SUM(CASE WHEN b.batter_runs IN (4, 6) THEN 1 ELSE 0 END), 0) AS boundary_count,
                    COALESCE(SUM(CASE WHEN b.legal_delivery AND b.total_runs = 0 THEN 1 ELSE 0 END), 0) AS dot_balls,
                    COALESCE(SUM(b.extras), 0) AS extras,
                    COALESCE(SUM(CASE WHEN b.wides_runs > 0 THEN b.wides_runs WHEN b.extra_type = 'WIDE' THEN b.extras ELSE 0 END), 0) AS wides,
                    COALESCE(SUM(CASE WHEN b.noballs_runs > 0 THEN b.noballs_runs WHEN b.extra_type = 'NO_BALL' THEN b.extras ELSE 0 END), 0) AS no_balls
                FROM bounded_matches m
                JOIN ball_events b ON b.match_id = m.id
                WHERE b.is_super_over = FALSE
                GROUP BY phase_code
                """;

        final int[] boundedMatchesHolder = new int[]{0};
        List<PhaseBreakdownDto> phases = namedJdbc.query(sql, params, (rs, rowNum) -> {
            boundedMatchesHolder[0] = rs.getInt("bounded_matches_count");
            String code = rs.getString("phase_code");
            return buildBreakdown(
                    code,
                    fmt,
                    bounds,
                    rs.getInt("runs"),
                    rs.getInt("wickets"),
                    rs.getInt("legal_balls"),
                    rs.getInt("balls_faced"),
                    rs.getInt("boundary_count"),
                    rs.getInt("dot_balls"),
                    rs.getInt("extras"),
                    rs.getInt("wides"),
                    rs.getInt("no_balls")
            );
        });

        int matchesCount = boundedMatchesHolder[0];
        BattingBowlingComparisonDto battingVsBowling = null;
        if (!phases.isEmpty() && team != null && !team.isBlank()) {
            int totalRuns = phases.stream().mapToInt(PhaseBreakdownDto::runs).sum();
            int totalBallsFaced = phases.stream().mapToInt(PhaseBreakdownDto::ballsFaced).sum();
            int totalLegalBalls = phases.stream().mapToInt(PhaseBreakdownDto::legalBalls).sum();
            int totalWickets = phases.stream().mapToInt(PhaseBreakdownDto::wickets).sum();
            double sr = totalBallsFaced > 0 ? round2((totalRuns * 100.0) / totalBallsFaced) : 0.0;
            double econ = totalLegalBalls > 0 ? round2((totalRuns * 6.0) / totalLegalBalls) : 0.0;
            battingVsBowling = new BattingBowlingComparisonDto(totalRuns, totalRuns, sr, econ, totalWickets);
        }
        String status = phases.isEmpty() || matchesCount == 0 ? "INSUFFICIENT_DATA" : "READY";
        String statusMessage = phases.isEmpty()
                ? "No canonical public archive deliveries matched the phase filter."
                : "Aggregated across " + matchesCount + " canonical archived match(es) (regulation overs; Super Overs excluded).";

        return new PhaseAnalyticsReport(
                status,
                statusMessage,
                fmt != null ? fmt.name() : "ALL_FORMATS",
                matchesCount,
                phases,
                battingVsBowling,
                false,
                TEST_SESSION_NOTE,
                fmt == MatchFormat.TEST ? "CONFIGURABLE_ANALYTICAL_BUCKETS" : "FORMAT_OVER_PHASES",
                true,
                matchesCount > 0 ? "CRICSHEET_ARCHIVE" : "NO_ARCHIVE_DATA",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    @Transactional(readOnly = true)
    public PhaseAnalyticsReport analyzeLocalMatch(
            UUID matchId,
            Integer ppEndOverOverride,
            Integer middleEndOverOverride
    ) {
        MatchState state = matchService.reconstructState(matchId);
        MatchFormat fmt = state.format();
        PhaseBounds bounds = resolveBounds(fmt, ppEndOverOverride, middleEndOverOverride);

        Map<String, PhaseAccumulator> accMap = new LinkedHashMap<>();
        boolean hasSuperOvers = false;
        int inningsCount = 0;

        for (int innNum = 1; innNum <= state.maxInningsCount(); innNum++) {
            InningsState inn = state.innings(innNum);
            if (inn.deliveries().isEmpty()) {
                continue;
            }
            inningsCount++;
            for (BallEvent ev : inn.deliveries()) {
                String code = classifyPhase(fmt, innNum, ev.overNumber(), bounds);
                accMap.computeIfAbsent(code, k -> new PhaseAccumulator()).add(ev);
            }
        }

        List<PhaseBreakdownDto> phases = accMap.entrySet().stream()
                .map(e -> e.getValue().toDto(e.getKey(), fmt, bounds))
                .toList();

        String status = phases.isEmpty() ? "INSUFFICIENT_DATA" : "READY";
        return new PhaseAnalyticsReport(
                status,
                phases.isEmpty() ? "No regulation deliveries recorded for this match." : "Computed across " + inningsCount + " innings.",
                fmt.name(),
                1,
                phases,
                null,
                false,
                TEST_SESSION_NOTE,
                fmt == MatchFormat.TEST ? "CONFIGURABLE_ANALYTICAL_BUCKETS" : "FORMAT_OVER_PHASES",
                hasSuperOvers,
                "LOCAL_MATCH",
                "CrickBro MatchEngine"
        );
    }

    public PhaseAnalyticsReport analyzeLiveMatch(
            String matchId,
            Integer ppEndOverOverride,
            Integer middleEndOverOverride
    ) {
        NormalizedMatchCentre centre = liveCacheService.getMatchCentre(matchId, false);
        MatchFormat fmt = centre.summary() != null && centre.summary().format() != null
                ? centre.summary().format()
                : MatchFormat.T20;
        PhaseBounds bounds = resolveBounds(fmt, ppEndOverOverride, middleEndOverOverride);

        Map<String, PhaseAccumulator> accMap = new LinkedHashMap<>();
        List<NormalizedBallEntry> balls = centre.recentDeliveries() != null ? centre.recentDeliveries() : List.of();
        for (NormalizedBallEntry ev : balls) {
            int innNum = ev.inningsNumber() > 0 ? ev.inningsNumber() : 1;
            String code = classifyPhase(fmt, innNum, ev.over(), bounds);
            accMap.computeIfAbsent(code, k -> new PhaseAccumulator()).addLive(ev);
        }

        List<PhaseBreakdownDto> phases = accMap.entrySet().stream()
                .map(e -> e.getValue().toDto(e.getKey(), fmt, bounds))
                .toList();

        return new PhaseAnalyticsReport(
                phases.isEmpty() ? "INSUFFICIENT_DATA" : "PARTIAL_DATA",
                phases.isEmpty()
                        ? "Live provider ball-by-ball feed is unavailable for phase splits."
                        : "Computed from available live provider recent-ball feed.",
                fmt.name(),
                1,
                phases,
                null,
                false,
                TEST_SESSION_NOTE,
                fmt == MatchFormat.TEST ? "CONFIGURABLE_ANALYTICAL_BUCKETS" : "FORMAT_OVER_PHASES",
                false,
                "LIVE_PROVIDER",
                "Live Cricket Data Provider"
        );
    }

    public String classifyPhase(MatchFormat fmt, int inningsNumber, int overNumber, PhaseBounds bounds) {
        if (fmt == MatchFormat.TEST) {
            if (inningsNumber == 4) {
                return "TEST_FOURTH_INNINGS";
            }
            if (overNumber <= bounds.firstEnd()) {
                return "OPENING_SPELL";
            }
            if (overNumber <= bounds.secondEnd()) {
                return "MIDDLE_OVERS";
            }
            return "LATE_OVERS";
        }
        if (overNumber <= bounds.firstEnd()) {
            return "POWERPLAY";
        }
        if (overNumber <= bounds.secondEnd()) {
            return "MIDDLE";
        }
        return "DEATH";
    }

    public PhaseBounds resolveBounds(MatchFormat fmt, Integer ppEndOverride, Integer midEndOverride) {
        int defaultFirst;
        int defaultSecond;
        if (fmt == MatchFormat.ODI) {
            defaultFirst = properties.getOdiPowerplayEndOver();
            defaultSecond = properties.getOdiMiddleEndOver();
        } else if (fmt == MatchFormat.TEST) {
            defaultFirst = properties.getTestOpeningEndOver();
            defaultSecond = properties.getTestMiddleEndOver();
        } else {
            defaultFirst = properties.getT20PowerplayEndOver();
            defaultSecond = properties.getT20MiddleEndOver();
        }
        int first = ppEndOverride != null ? ppEndOverride : defaultFirst;
        int second = midEndOverride != null ? midEndOverride : defaultSecond;
        if (first < 0 || second <= first || second > 200) {
            throw new IllegalArgumentException("Invalid phase over boundaries: ppEnd=" + first + ", middleEnd=" + second);
        }
        return new PhaseBounds(first, second);
    }

    private PhaseBreakdownDto buildBreakdown(
            String code,
            MatchFormat fmt,
            PhaseBounds bounds,
            int runs,
            int wickets,
            int legalBalls,
            int ballsFaced,
            int boundaryCount,
            int dotBalls,
            int extras,
            int wides,
            int noBalls
    ) {
        double runRate = legalBalls > 0 ? round2((runs * 6.0) / legalBalls) : 0.0;
        double boundaryPct = legalBalls > 0 ? round2((boundaryCount * 100.0) / legalBalls) : 0.0;
        double dotPct = legalBalls > 0 ? round2((dotBalls * 100.0) / legalBalls) : 0.0;
        String oversFormatted = (legalBalls / 6) + "." + (legalBalls % 6);

        return new PhaseBreakdownDto(
                code,
                labelFor(code),
                rangeLabelFor(code, bounds),
                runs,
                wickets,
                legalBalls,
                ballsFaced,
                oversFormatted,
                runRate,
                boundaryCount,
                boundaryPct,
                dotBalls,
                dotPct,
                extras,
                wides,
                noBalls
        );
    }

    private static String labelFor(String code) {
        return switch (code) {
            case "POWERPLAY" -> "Powerplay";
            case "MIDDLE" -> "Middle Overs";
            case "DEATH" -> "Death Overs";
            case "OPENING_SPELL" -> "Opening Overs (Analytical Bucket)";
            case "MIDDLE_OVERS" -> "Middle Overs (Analytical Bucket)";
            case "LATE_OVERS" -> "Late Overs (Analytical Bucket)";
            case "TEST_FOURTH_INNINGS" -> "4th Innings";
            default -> code;
        };
    }

    private static String rangeLabelFor(String code, PhaseBounds bounds) {
        return switch (code) {
            case "POWERPLAY", "OPENING_SPELL" -> "Overs 1-" + (bounds.firstEnd() + 1);
            case "MIDDLE", "MIDDLE_OVERS" -> "Overs " + (bounds.firstEnd() + 2) + "-" + (bounds.secondEnd() + 1);
            case "DEATH", "LATE_OVERS" -> "Overs " + (bounds.secondEnd() + 2) + "+";
            case "TEST_FOURTH_INNINGS" -> "Innings 4";
            default -> code;
        };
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

    private PhaseAnalyticsReport emptyArchiveReport(String message, MatchFormat fmt, PhaseBounds bounds) {
        return new PhaseAnalyticsReport(
                "INSUFFICIENT_DATA",
                message,
                fmt != null ? fmt.name() : "ALL_FORMATS",
                0,
                List.of(),
                null,
                false,
                TEST_SESSION_NOTE,
                fmt == MatchFormat.TEST ? "CONFIGURABLE_ANALYTICAL_BUCKETS" : "FORMAT_OVER_PHASES",
                false,
                "NO_ARCHIVE_DATA",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public record PhaseBounds(int firstEnd, int secondEnd) {
    }

    public record PhaseBreakdownDto(
            String phaseCode,
            String phaseLabel,
            String overRangeLabel,
            int runs,
            int wickets,
            int legalBalls,
            int ballsFaced,
            String oversFormatted,
            double runRate,
            int boundaryCount,
            double boundaryPercentage,
            int dotBalls,
            double dotBallPercentage,
            int extras,
            int wides,
            int noBalls
    ) {
    }

    public record BattingBowlingComparisonDto(
            int battingRuns,
            int bowlingRunsConceded,
            double battingStrikeRate,
            double bowlingEconomy,
            int wicketsTaken
    ) {
    }

    public record PhaseAnalyticsReport(
            String status,
            String statusMessage,
            String scopeLabel,
            int matchesEvaluated,
            List<PhaseBreakdownDto> phases,
            BattingBowlingComparisonDto battingVsBowling,
            boolean sessionAnalyticsAvailable,
            String sessionAnalyticsNote,
            String testPhaseBasis,
            boolean superOversExcluded,
            String dataSource,
            String attribution
    ) {
    }

    private final class PhaseAccumulator {
        int runs;
        int wickets;
        int legalBalls;
        int ballsFaced;
        int boundaries;
        int dots;
        int extras;
        int wides;
        int noBalls;

        void add(BallEvent ev) {
            runs += ev.totalRuns();
            if (ev.wicket()) wickets++;
            if (ev.legalDelivery()) {
                legalBalls++;
                if (ev.totalRuns() == 0) dots++;
            }
            if (ev.legalDelivery() || ev.extraType() == ExtraType.NO_BALL) {
                ballsFaced++;
            }
            if (ev.batterRuns() == 4 || ev.batterRuns() == 6) {
                boundaries++;
            }
            extras += ev.extras();
            if (ev.widesRuns() > 0) {
                wides += ev.widesRuns();
            } else if (ev.extraType() == ExtraType.WIDE) {
                wides += ev.extras();
            }
            if (ev.noballsRuns() > 0) {
                noBalls += ev.noballsRuns();
            } else if (ev.extraType() == ExtraType.NO_BALL) {
                noBalls += ev.extras();
            }
        }

        void addLive(NormalizedBallEntry ev) {
            runs += ev.runs();
            if (ev.wicket()) wickets++;
            legalBalls++;
            ballsFaced++;
            if (ev.runs() == 0) dots++;
            if (ev.runs() == 4 || ev.runs() == 6) {
                boundaries++;
            }
        }

        PhaseBreakdownDto toDto(String code, MatchFormat fmt, PhaseBounds bounds) {
            return buildBreakdown(code, fmt, bounds, runs, wickets, legalBalls, ballsFaced, boundaries, dots, extras, wides, noBalls);
        }
    }
}
