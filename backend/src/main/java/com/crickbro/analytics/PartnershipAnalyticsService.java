package com.crickbro.analytics;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class PartnershipAnalyticsService {

    private final NamedParameterJdbcTemplate namedJdbc;
    private final MatchService matchService;
    private final CricketDataCacheService liveCacheService;

    @Autowired
    public PartnershipAnalyticsService(
            @Autowired(required = false) NamedParameterJdbcTemplate namedJdbc,
            MatchService matchService,
            CricketDataCacheService liveCacheService
    ) {
        this.namedJdbc = namedJdbc;
        this.matchService = matchService;
        this.liveCacheService = liveCacheService;
    }

    @Transactional(readOnly = true)
    public MatchPartnershipsReport analyzeLocalMatch(UUID matchId) {
        MatchState state = matchService.reconstructState(matchId);
        List<InningsPartnershipsDto> inningsList = new ArrayList<>();
        boolean anyPartial = false;

        for (int innNum = 1; innNum <= state.maxInningsCount(); innNum++) {
            InningsState inn = state.innings(innNum);
            if (inn.deliveries().isEmpty()) {
                continue;
            }
            ExtractionResult res = reconstructInningsPartnerships(inn.deliveries(), inn.striker(), inn.nonStriker());
            if (res.partialData()) {
                anyPartial = true;
            }
            inningsList.add(new InningsPartnershipsDto(innNum, inn.battingTeam(), res.partnerships()));
        }

        String status = inningsList.isEmpty()
                ? "INSUFFICIENT_DATA"
                : (anyPartial ? "PARTIAL_DATA" : "READY");
        String msg = inningsList.isEmpty()
                ? "No deliveries recorded for this match."
                : (anyPartial
                        ? "Partnerships reconstructed with partial batter identity metadata."
                        : "Partnerships reconstructed across " + inningsList.size() + " innings.");

        return new MatchPartnershipsReport(
                matchId.toString(),
                status,
                msg,
                inningsList,
                "LOCAL_MATCH",
                "CrickBro MatchEngine"
        );
    }

    public MatchPartnershipsReport analyzeLiveMatch(String matchId) {
        liveCacheService.getMatchCentre(matchId, false);
        return new MatchPartnershipsReport(
                matchId,
                "INSUFFICIENT_DATA",
                "Live provider ball-by-ball partnership reconstruction requires full innings delivery sequence.",
                List.of(),
                "LIVE_PROVIDER",
                "Live Cricket Data Provider"
        );
    }

    public ExtractionResult reconstructInningsPartnerships(
            List<BallEvent> deliveries,
            String currentStriker,
            String currentNonStriker
    ) {
        if (deliveries == null || deliveries.isEmpty()) {
            return new ExtractionResult(List.of(), false);
        }

        List<PartnershipDetailDto> list = new ArrayList<>();
        boolean partialData = false;

        String batA = cleanName(deliveries.get(0).batter());
        String batB = cleanName(deliveries.get(0).nonStriker());
        if (batA == null || batB == null) {
            partialData = true;
        }

        int standRuns = 0;
        int standLegalBalls = 0;
        int standBallsFaced = 0;
        int standExtras = 0;
        int wicketNumber = 1;

        for (int i = 0; i < deliveries.size(); i++) {
            BallEvent ev = deliveries.get(i);
            String evBat = cleanName(ev.batter());
            String evNonBat = cleanName(ev.nonStriker());
            if (evBat == null || evNonBat == null) {
                partialData = true;
            }

            // Detect RETIRED_HURT pair transition when previous delivery did not end the stand via wicket
            if (i > 0 && (standRuns > 0 || standLegalBalls > 0 || standBallsFaced > 0)
                    && !samePair(batA, batB, evBat, evNonBat)) {
                list.add(buildDto(wicketNumber, batA, batB, standRuns, standLegalBalls, standBallsFaced, standExtras, false, "RETIRED_HURT"));
                standRuns = 0;
                standLegalBalls = 0;
                standBallsFaced = 0;
                standExtras = 0;
                batA = evBat;
                batB = evNonBat;
            }

            standRuns += ev.totalRuns();
            standExtras += ev.extras();
            if (ev.legalDelivery()) {
                standLegalBalls++;
            }
            if (ev.legalDelivery() || ev.extraType() == ExtraType.NO_BALL) {
                standBallsFaced++;
            }

            boolean isRetiredHurt = ev.dismissalType() == DismissalType.RETIRED_HURT;
            boolean isRetiredOut = ev.dismissalType() == DismissalType.RETIRED_OUT;

            if (ev.wicket() || isRetiredHurt) {
                String endReason = isRetiredHurt
                        ? "RETIRED_HURT"
                        : (isRetiredOut ? "RETIRED_OUT" : "WICKET");
                list.add(buildDto(wicketNumber, batA, batB, standRuns, standLegalBalls, standBallsFaced, standExtras, false, endReason));
                if (!isRetiredHurt) {
                    wicketNumber++;
                }
                standRuns = 0;
                standLegalBalls = 0;
                standBallsFaced = 0;
                standExtras = 0;

                String dismissed = cleanName(ev.dismissedBatter()) != null ? cleanName(ev.dismissedBatter()) : evBat;
                String survivor = (dismissed != null && dismissed.equalsIgnoreCase(batA)) ? batB : batA;
                String incoming = cleanName(ev.nextBatter());
                if (incoming == null && i + 1 < deliveries.size()) {
                    BallEvent nextEv = deliveries.get(i + 1);
                    String nBat = cleanName(nextEv.batter());
                    String nNon = cleanName(nextEv.nonStriker());
                    if (survivor != null && survivor.equalsIgnoreCase(nBat)) {
                        incoming = nNon;
                    } else if (survivor != null && survivor.equalsIgnoreCase(nNon)) {
                        incoming = nBat;
                    } else {
                        incoming = nBat;
                    }
                }
                batA = survivor;
                batB = incoming;
            }
        }

        if (standRuns > 0 || standLegalBalls > 0 || standBallsFaced > 0) {
            String left = cleanName(currentStriker) != null ? cleanName(currentStriker) : batA;
            String right = cleanName(currentNonStriker) != null ? cleanName(currentNonStriker) : batB;
            list.add(buildDto(wicketNumber, left, right, standRuns, standLegalBalls, standBallsFaced, standExtras, true, "UNBROKEN"));
        }

        return new ExtractionResult(List.copyOf(list), partialData);
    }

    @Transactional(readOnly = true)
    public ArchivePartnershipsReport analyzeArchive(
            String rawFormat,
            String season,
            String team,
            String player,
            Integer wicketNumber,
            int page,
            int size
    ) {
        if (wicketNumber != null && (wicketNumber < 1 || wicketNumber > 10)) {
            throw new IllegalArgumentException("wicketNumber must be between 1 and 10");
        }
        MatchFormat fmt = parseFormat(rawFormat);
        int safePage = Math.max(0, Math.min(page, 100));
        int safeSize = Math.max(1, Math.min(size, 50));

        if (namedJdbc == null) {
            return new ArchivePartnershipsReport(
                    "INSUFFICIENT_DATA", "Database unavailable.", 0, 0, null, null,
                    List.of(), List.of(), List.of(), safePage, safeSize, 0L, 0,
                    "NO_ARCHIVE_DATA", PlayerMatchupService.CRICSHEET_ATTRIBUTION
            );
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
                           AND (LOWER(TRIM(bp.batter)) = :player OR LOWER(TRIM(bp.non_striker)) = :player)
                     )
                    """);
            params.addValue("player", player.trim().toLowerCase(Locale.ROOT));
        }

        String baseCte = """
                WITH bounded_matches AS (
                    SELECT m.id, m.format, m.season, m.team_a, m.team_b, m.match_date
                    FROM matches m
                """ + where + """
                    ORDER BY m.match_date DESC NULLS LAST, m.created_at DESC
                    LIMIT 200
                ),
                ordered_balls AS (
                    SELECT
                        b.match_id,
                        m.format,
                        m.team_a,
                        m.team_b,
                        m.match_date,
                        b.innings_number,
                        b.is_super_over,
                        b.super_over_round,
                        b.event_sequence,
                        b.batter,
                        b.non_striker,
                        b.total_runs,
                        b.extras,
                        b.legal_delivery,
                        b.extra_type,
                        b.wicket,
                        1 + COALESCE(SUM(CASE WHEN b.wicket AND (b.dismissal_type IS NULL OR b.dismissal_type <> 'RETIRED_HURT') THEN 1 ELSE 0 END) OVER (
                            PARTITION BY b.match_id, b.innings_number, b.is_super_over, b.super_over_round
                            ORDER BY b.event_sequence
                            ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING
                        ), 0) AS wicket_num,
                        CASE
                            WHEN LAG(LEAST(LOWER(TRIM(b.batter)), LOWER(TRIM(b.non_striker)))) OVER (
                                PARTITION BY b.match_id, b.innings_number, b.is_super_over, b.super_over_round
                                ORDER BY b.event_sequence
                            ) IS NOT NULL
                            AND (
                                LAG(LEAST(LOWER(TRIM(b.batter)), LOWER(TRIM(b.non_striker)))) OVER (
                                    PARTITION BY b.match_id, b.innings_number, b.is_super_over, b.super_over_round
                                    ORDER BY b.event_sequence
                                ) <> LEAST(LOWER(TRIM(b.batter)), LOWER(TRIM(b.non_striker)))
                                OR LAG(GREATEST(LOWER(TRIM(b.batter)), LOWER(TRIM(b.non_striker)))) OVER (
                                    PARTITION BY b.match_id, b.innings_number, b.is_super_over, b.super_over_round
                                    ORDER BY b.event_sequence
                                ) <> GREATEST(LOWER(TRIM(b.batter)), LOWER(TRIM(b.non_striker)))
                            )
                            THEN 1 ELSE 0
                        END AS pair_changed
                    FROM bounded_matches m
                    JOIN ball_events b ON b.match_id = m.id
                    WHERE b.is_super_over = FALSE
                ),
                stand_tagged AS (
                    SELECT
                        *,
                        SUM(pair_changed) OVER (
                            PARTITION BY match_id, innings_number, is_super_over, super_over_round
                            ORDER BY event_sequence
                        ) AS stand_seq
                    FROM ordered_balls
                ),
                stands AS (
                    SELECT
                        match_id,
                        format,
                        team_a,
                        team_b,
                        match_date,
                        innings_number,
                        is_super_over,
                        super_over_round,
                        stand_seq,
                        wicket_num,
                        MIN(LEAST(TRIM(batter), TRIM(non_striker))) AS batter_a,
                        MAX(GREATEST(TRIM(batter), TRIM(non_striker))) AS batter_b,
                        SUM(total_runs) AS runs,
                        SUM(CASE WHEN legal_delivery THEN 1 ELSE 0 END) AS legal_balls,
                        SUM(CASE WHEN legal_delivery OR extra_type = 'NO_BALL' THEN 1 ELSE 0 END) AS balls_faced,
                        SUM(extras) AS extras,
                        BOOL_OR(wicket) AS ended_by_wicket
                    FROM stand_tagged
                    GROUP BY match_id, format, team_a, team_b, match_date, innings_number, is_super_over, super_over_round, stand_seq, wicket_num
                )
                """;

        String wicketFilter = wicketNumber != null ? " WHERE wicket_num = :wicketNum" : "";
        if (wicketNumber != null) {
            params.addValue("wicketNum", wicketNumber);
        }

        List<WicketWisePartnershipDto> wicketWise = namedJdbc.query(
                baseCte + """
                        SELECT
                            wicket_num,
                            COUNT(*) AS stands_count,
                            ROUND(AVG(runs)::numeric, 2) AS avg_runs,
                            ROUND(AVG(legal_balls)::numeric, 2) AS avg_balls,
                            MAX(runs) AS max_runs
                        FROM stands
                        """ + wicketFilter + """
                        GROUP BY wicket_num
                        ORDER BY wicket_num ASC
                        """,
                params,
                (rs, rowNum) -> new WicketWisePartnershipDto(
                        rs.getInt("wicket_num"),
                        rs.getInt("stands_count"),
                        rs.getDouble("avg_runs"),
                        rs.getDouble("avg_balls"),
                        rs.getInt("max_runs")
                )
        );

        params.addValue("limit", safeSize);
        params.addValue("offset", safePage * safeSize);
        List<ArchivePartnershipRecordDto> highest = namedJdbc.query(
                baseCte + """
                        SELECT
                            match_id,
                            format,
                            team_a || ' vs ' || team_b AS fixture,
                            innings_number,
                            wicket_num,
                            batter_a,
                            batter_b,
                            runs,
                            legal_balls,
                            balls_faced,
                            ended_by_wicket
                        FROM stands
                        """ + wicketFilter + """
                        ORDER BY runs DESC, legal_balls ASC, match_date DESC NULLS LAST
                        LIMIT :limit OFFSET :offset
                        """,
                params,
                (rs, rowNum) -> {
                    int runs = rs.getInt("runs");
                    int legalBalls = rs.getInt("legal_balls");
                    double rr = legalBalls > 0 ? round2((runs * 6.0) / legalBalls) : 0.0;
                    return new ArchivePartnershipRecordDto(
                            rs.getObject("match_id", UUID.class).toString(),
                            rs.getString("format"),
                            rs.getString("fixture"),
                            rs.getInt("innings_number"),
                            rs.getInt("wicket_num"),
                            rs.getString("batter_a"),
                            rs.getString("batter_b"),
                            runs,
                            legalBalls,
                            rs.getInt("balls_faced"),
                            rr,
                            !rs.getBoolean("ended_by_wicket")
                    );
                }
        );

        List<BatterPairComparisonDto> topPairs = namedJdbc.query(
                baseCte + """
                        SELECT
                            LEAST(batter_a, batter_b) AS pair_a,
                            GREATEST(batter_a, batter_b) AS pair_b,
                            COUNT(*) AS stands_count,
                            SUM(runs) AS total_runs,
                            ROUND(AVG(runs)::numeric, 2) AS avg_runs,
                            MAX(runs) AS highest_stand
                        FROM stands
                        """ + wicketFilter + """
                        GROUP BY LEAST(batter_a, batter_b), GREATEST(batter_a, batter_b)
                        ORDER BY total_runs DESC, stands_count DESC
                        LIMIT 10
                        """,
                params,
                (rs, rowNum) -> new BatterPairComparisonDto(
                        rs.getString("pair_a"),
                        rs.getString("pair_b"),
                        rs.getInt("stands_count"),
                        rs.getInt("total_runs"),
                        rs.getDouble("avg_runs"),
                        rs.getInt("highest_stand")
                )
        );

        long totalStands = wicketWise.stream().mapToLong(WicketWisePartnershipDto::standsCount).sum();
        int totalPages = totalStands == 0 ? 0 : (int) Math.ceil((double) totalStands / safeSize);
        Double avgRuns = totalStands > 0
                ? round2(wicketWise.stream().mapToDouble(w -> w.averageRuns() * w.standsCount()).sum() / totalStands)
                : null;
        Double avgBalls = totalStands > 0
                ? round2(wicketWise.stream().mapToDouble(w -> w.averageBalls() * w.standsCount()).sum() / totalStands)
                : null;

        String status = totalStands == 0 ? "INSUFFICIENT_DATA" : "READY";
        String msg = totalStands == 0
                ? "No canonical public archive partnerships matched the filter."
                : "Aggregated " + totalStands + " partnership stand(s) from canonical public archive.";

        return new ArchivePartnershipsReport(
                status,
                msg,
                (int) Math.min(200, totalStands),
                (int) totalStands,
                avgRuns,
                avgBalls,
                wicketWise,
                highest,
                topPairs,
                safePage,
                safeSize,
                totalStands,
                totalPages,
                totalStands > 0 ? "CRICSHEET_ARCHIVE" : "NO_ARCHIVE_DATA",
                PlayerMatchupService.CRICSHEET_ATTRIBUTION
        );
    }

    private PartnershipDetailDto buildDto(
            int wicketNumber,
            String batA,
            String batB,
            int runs,
            int legalBalls,
            int ballsFaced,
            int extras,
            boolean unbroken,
            String endReason
    ) {
        double rr = legalBalls > 0 ? round2((runs * 6.0) / legalBalls) : 0.0;
        return new PartnershipDetailDto(
                wicketNumber,
                batA,
                batB,
                runs,
                legalBalls,
                ballsFaced,
                rr,
                extras,
                unbroken,
                endReason
        );
    }

    private static boolean samePair(String a1, String b1, String a2, String b2) {
        if (a1 == null || b1 == null || a2 == null || b2 == null) {
            return true;
        }
        return (a1.equalsIgnoreCase(a2) && b1.equalsIgnoreCase(b2))
                || (a1.equalsIgnoreCase(b2) && b1.equalsIgnoreCase(a2));
    }

    private static String cleanName(String raw) {
        return (raw != null && !raw.isBlank()) ? raw.trim() : null;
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

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public record ExtractionResult(List<PartnershipDetailDto> partnerships, boolean partialData) {
    }

    public record PartnershipDetailDto(
            int wicketNumber,
            String batterA,
            String batterB,
            int runs,
            int legalBalls,
            int ballsFaced,
            double runRate,
            int extras,
            boolean unbroken,
            String endReason
    ) {
    }

    public record InningsPartnershipsDto(
            int inningsNumber,
            String battingTeam,
            List<PartnershipDetailDto> partnerships
    ) {
    }

    public record MatchPartnershipsReport(
            String matchId,
            String status,
            String statusMessage,
            List<InningsPartnershipsDto> innings,
            String dataSource,
            String attribution
    ) {
    }

    public record WicketWisePartnershipDto(
            int wicketNumber,
            int standsCount,
            double averageRuns,
            double averageBalls,
            int highestRuns
    ) {
    }

    public record ArchivePartnershipRecordDto(
            String matchId,
            String format,
            String fixture,
            int inningsNumber,
            int wicketNumber,
            String batterA,
            String batterB,
            int runs,
            int legalBalls,
            int ballsFaced,
            double runRate,
            boolean unbroken
    ) {
    }

    public record BatterPairComparisonDto(
            String batterA,
            String batterB,
            int standsCount,
            int totalRuns,
            double averageRuns,
            int highestStand
    ) {
    }

    public record ArchivePartnershipsReport(
            String status,
            String statusMessage,
            int matchesEvaluated,
            int totalPartnerships,
            Double averagePartnershipRuns,
            Double averagePartnershipBalls,
            List<WicketWisePartnershipDto> wicketWiseBreakdown,
            List<ArchivePartnershipRecordDto> highestPartnerships,
            List<BatterPairComparisonDto> topBatterPairs,
            int page,
            int size,
            long totalElements,
            int totalPages,
            String dataSource,
            String attribution
    ) {
    }
}
