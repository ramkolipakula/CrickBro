package com.crickbro.cricketdata;

import java.time.Instant;
import java.util.List;

public final class NormalizedMatchModels {

    private NormalizedMatchModels() {
    }

    public enum FreshnessStatus {
        FRESH,
        STALE_CACHE,
        RATE_LIMITED,
        PROVIDER_ERROR,
        UNCONFIGURED
    }

    public record TeamBadge(
            String name,
            String shortName,
            String logoUrl
    ) {
    }

    public record InningsSummary(
            String inningLabel,
            int inningsNumber,
            String battingTeam,
            int runs,
            int wickets,
            String overs,
            int legalBalls,
            boolean declared
    ) {
    }

    public record NormalizedMatchSummary(
            String matchId,
            String name,
            MatchFormat format,
            String seriesName,
            String seriesId,
            List<TeamBadge> teams,
            String venue,
            Instant startTimeUtc,
            String statusText,
            DiscoveryCategory category,
            List<InningsSummary> scores,
            boolean matchStarted,
            boolean matchEnded,
            String dataSource
    ) {
    }

    public record NormalizedBatterLine(
            String name,
            String dismissalText,
            int runs,
            int balls,
            int fours,
            int sixes,
            double strikeRate,
            boolean out
    ) {
    }

    public record NormalizedBowlerLine(
            String name,
            String overs,
            int legalBalls,
            int maidens,
            int runsConceded,
            int wickets,
            double economy,
            int wides,
            int noBalls,
            Integer maxOversAllowed,
            Integer legalBallsRemaining,
            String oversRemaining
    ) {
    }

    public record NormalizedFallOfWicket(
            int wicketNumber,
            String batter,
            int score,
            String overs
    ) {
    }

    public record NormalizedScorecardInnings(
            int inningsNumber,
            String inningLabel,
            String battingTeam,
            String bowlingTeam,
            int runs,
            int wickets,
            String overs,
            int legalBalls,
            List<NormalizedBatterLine> batting,
            List<NormalizedBowlerLine> bowling,
            List<NormalizedFallOfWicket> fallOfWickets
    ) {
    }

    public record NormalizedBallEntry(
            int inningsNumber,
            int over,
            int ball,
            String batter,
            String bowler,
            int runs,
            String outcomeLabel,
            boolean wicket,
            String commentary
    ) {
    }

    public record NormalizedMatchCentre(
            NormalizedMatchSummary summary,
            Integer currentInningsNumber,
            String battingTeam,
            String bowlingTeam,
            int runs,
            int wickets,
            int legalBalls,
            String overs,
            Integer maxOvers,
            Integer ballsRemaining,
            Integer target,
            Integer runsRequired,
            Double currentRunRate,
            Double requiredRunRate,
            Integer wicketsRemaining,
            List<NormalizedBatterLine> currentBatters,
            NormalizedBowlerLine currentBowler,
            List<NormalizedScorecardInnings> innings,
            List<NormalizedBowlerLine> bowlingQuota,
            List<NormalizedBallEntry> recentDeliveries,
            List<String> playingXiTeamA,
            List<String> playingXiTeamB,
            boolean ballByBallAvailable,
            String dataSource,
            Instant lastUpdatedAt,
            FreshnessStatus freshnessStatus,
            String providerNotice
    ) {
    }

    public record LiveDashboardResponse(
            boolean configured,
            String providerName,
            FreshnessStatus freshnessStatus,
            Instant lastUpdatedAt,
            String providerNotice,
            Integer hitsToday,
            Integer hitsLimit,
            List<NormalizedMatchSummary> liveMatches,
            List<NormalizedMatchSummary> upcomingMatches,
            List<NormalizedMatchSummary> recentMatches
    ) {
    }
}
