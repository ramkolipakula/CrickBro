package com.crickbro.discovery;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.service.MatchService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class MatchPreviewService {

    private static final int ARCHIVE_WINDOW = 20;
    private static final int FORM_LIMIT = 5;
    private static final int MIN_H2H_FOR_OUTLOOK = 3;
    private static final int MIN_TEAM_MATCHES_FOR_OUTLOOK = 3;
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final MatchService matchService;
    private final MatchRepository matchRepository;
    private final CricketDataCacheService cacheService;

    public MatchPreviewService(
            MatchService matchService,
            MatchRepository matchRepository,
            CricketDataCacheService cacheService
    ) {
        this.matchService = matchService;
        this.matchRepository = matchRepository;
        this.cacheService = cacheService;
    }

    @Transactional(readOnly = true)
    public MatchPreviewDto getLocalMatchPreview(UUID matchId) {
        MatchEntity match = matchService.findMatchOrThrow(matchId);
        return buildPreview(
                match.getId().toString(),
                "LOCAL",
                match.getTeamA(),
                match.getTeamB(),
                match.getFormat().name(),
                match.getVenue(),
                match.getId()
        );
    }

    @Transactional(readOnly = true)
    public MatchPreviewDto getLiveMatchPreview(
            String matchId,
            String teamAHint,
            String teamBHint,
            String formatHint,
            String venueHint
    ) {
        NormalizedMatchSummary matchedSummary = findInDashboard(matchId);
        if (matchedSummary != null) {
            String tA = matchedSummary.teams().size() > 0 ? matchedSummary.teams().get(0).name() : "Team A";
            String tB = matchedSummary.teams().size() > 1 ? matchedSummary.teams().get(1).name() : "Team B";
            return buildPreview(
                    matchId,
                    "LIVE",
                    tA,
                    tB,
                    matchedSummary.format().name(),
                    matchedSummary.venue(),
                    null
            );
        }

        if (teamAHint != null && !teamAHint.isBlank() && teamBHint != null && !teamBHint.isBlank()) {
            return buildPreview(
                    matchId,
                    "LIVE",
                    teamAHint.trim(),
                    teamBHint.trim(),
                    formatHint != null && !formatHint.isBlank() ? formatHint.trim() : "T20",
                    venueHint != null && !venueHint.isBlank() ? venueHint.trim() : null,
                    null
            );
        }

        NormalizedMatchCentre centre = cacheService.getMatchCentre(matchId, false);
        String tA = centre.summary().teams().size() > 0 ? centre.summary().teams().get(0).name() : centre.battingTeam();
        String tB = centre.summary().teams().size() > 1 ? centre.summary().teams().get(1).name() : centre.bowlingTeam();
        return buildPreview(
                matchId,
                "LIVE",
                tA,
                tB,
                centre.summary().format().name(),
                centre.summary().venue(),
                null
        );
    }

    private NormalizedMatchSummary findInDashboard(String matchId) {
        LiveDashboardResponse dash = cacheService.getDashboard(false);
        for (NormalizedMatchSummary s : dash.liveMatches()) {
            if (matchId.equals(s.matchId())) return s;
        }
        for (NormalizedMatchSummary s : dash.upcomingMatches()) {
            if (matchId.equals(s.matchId())) return s;
        }
        for (NormalizedMatchSummary s : dash.recentMatches()) {
            if (matchId.equals(s.matchId())) return s;
        }
        return null;
    }

    private MatchPreviewDto buildPreview(
            String matchId,
            String matchSource,
            String teamA,
            String teamB,
            String format,
            String venue,
            UUID excludeMatchId
    ) {
        boolean hasExclude = excludeMatchId != null;
        UUID excludeParam = hasExclude ? excludeMatchId : ZERO_UUID;

        TeamFormPreviewDto formA = computeTeamForm(teamA, hasExclude, excludeParam);
        TeamFormPreviewDto formB = computeTeamForm(teamB, hasExclude, excludeParam);
        HeadToHeadPreviewDto h2h = computeHeadToHead(teamA, teamB, hasExclude, excludeParam);
        VenuePreviewDto venuePreview = computeVenueSummary(venue, hasExclude, excludeParam);

        boolean hasArchiveData = formA.matchesEvaluated() > 0
                || formB.matchesEvaluated() > 0
                || h2h.totalMatches() > 0
                || (venuePreview != null && venuePreview.archivedMatches() > 0);

        Double teamAOutlook = null;
        Double teamBOutlook = null;
        String outlookBasis;
        String status;
        String statusMessage;

        if (h2h.totalMatches() >= MIN_H2H_FOR_OUTLOOK) {
            double h2hScoreA = (h2h.teamAWins() + 0.5 * h2h.drawsOrNoResult()) / h2h.totalMatches();
            double combinedA = hasTeamRates(formA, formB)
                    ? (0.6 * h2hScoreA + 0.4 * relativeFormShare(formA, formB))
                    : h2hScoreA;
            double clampedA = Math.min(0.85, Math.max(0.15, combinedA));
            teamAOutlook = Math.round(clampedA * 1000.0) / 10.0;
            teamBOutlook = Math.round((100.0 - teamAOutlook) * 10.0) / 10.0;
            outlookBasis = "Empirical archive H2H (" + h2h.totalMatches() + " matches) & recent form";
            status = "READY";
            statusMessage = "Pre-match outlook derived from public archived results.";
        } else if (formA.matchesEvaluated() >= MIN_TEAM_MATCHES_FOR_OUTLOOK
                && formB.matchesEvaluated() >= MIN_TEAM_MATCHES_FOR_OUTLOOK) {
            double shareA = relativeFormShare(formA, formB);
            double clampedA = Math.min(0.85, Math.max(0.15, shareA));
            teamAOutlook = Math.round(clampedA * 1000.0) / 10.0;
            teamBOutlook = Math.round((100.0 - teamAOutlook) * 10.0) / 10.0;
            outlookBasis = "Empirical recent form (" + formA.matchesEvaluated() + " vs " + formB.matchesEvaluated() + " archived matches)";
            status = "READY";
            statusMessage = "Pre-match outlook derived from recent archived team form.";
        } else {
            outlookBasis = "Insufficient archived matches";
            status = "INSUFFICIENT_DATA";
            statusMessage = hasArchiveData
                    ? "Partial form available; at least 3 archived H2H matches or 3 completed matches per team are required for a pre-match win outlook."
                    : "No archived public matches recorded for these teams yet.";
        }

        return new MatchPreviewDto(
                matchId,
                matchSource,
                teamA,
                teamB,
                format,
                venue,
                hasArchiveData,
                status,
                statusMessage,
                formA,
                formB,
                h2h,
                venuePreview,
                teamAOutlook,
                teamBOutlook,
                outlookBasis,
                hasArchiveData ? "PUBLIC_ARCHIVE" : "NO_ARCHIVE_DATA"
        );
    }

    private TeamFormPreviewDto computeTeamForm(String teamName, boolean hasExclude, UUID excludeId) {
        String lower = teamName != null ? teamName.trim().toLowerCase(Locale.ROOT) : "";
        if (lower.isEmpty()) {
            return new TeamFormPreviewDto(teamName, List.of(), 0, 0, 0, 0);
        }
        List<MatchEntity> matches = matchRepository.findRecentPublicCompletedByTeam(
                lower, hasExclude, excludeId, PageRequest.of(0, ARCHIVE_WINDOW)
        );
        int wins = 0;
        int losses = 0;
        int drawsOrNoResult = 0;
        List<String> form = new ArrayList<>();

        for (MatchEntity m : matches) {
            if (m.getOutcomeType() == MatchOutcomeType.WIN && m.getWinnerTeam() != null) {
                if (m.getWinnerTeam().trim().equalsIgnoreCase(teamName.trim())) {
                    wins++;
                    if (form.size() < FORM_LIMIT) form.add("W");
                } else {
                    losses++;
                    if (form.size() < FORM_LIMIT) form.add("L");
                }
            } else {
                drawsOrNoResult++;
                if (form.size() < FORM_LIMIT) {
                    form.add(m.getOutcomeType() == MatchOutcomeType.DRAW ? "D" : "N");
                }
            }
        }
        return new TeamFormPreviewDto(teamName, form, wins, losses, drawsOrNoResult, matches.size());
    }

    private HeadToHeadPreviewDto computeHeadToHead(String teamA, String teamB, boolean hasExclude, UUID excludeId) {
        String lowerA = teamA != null ? teamA.trim().toLowerCase(Locale.ROOT) : "";
        String lowerB = teamB != null ? teamB.trim().toLowerCase(Locale.ROOT) : "";
        if (lowerA.isEmpty() || lowerB.isEmpty()) {
            return new HeadToHeadPreviewDto(0, 0, 0, 0, "No head-to-head archive records.");
        }
        List<MatchEntity> matches = matchRepository.findRecentPublicHeadToHead(
                lowerA, lowerB, hasExclude, excludeId, PageRequest.of(0, ARCHIVE_WINDOW)
        );
        int aWins = 0;
        int bWins = 0;
        int other = 0;
        for (MatchEntity m : matches) {
            if (m.getOutcomeType() == MatchOutcomeType.WIN && m.getWinnerTeam() != null) {
                if (m.getWinnerTeam().trim().equalsIgnoreCase(teamA.trim())) {
                    aWins++;
                } else if (m.getWinnerTeam().trim().equalsIgnoreCase(teamB.trim())) {
                    bWins++;
                } else {
                    other++;
                }
            } else {
                other++;
            }
        }
        String summary = matches.isEmpty()
                ? "No archived head-to-head matches recorded yet."
                : teamA + " " + aWins + " – " + bWins + " " + teamB
                + (other > 0 ? " (" + other + " tie/draw/NR)" : "");
        return new HeadToHeadPreviewDto(matches.size(), aWins, bWins, other, summary);
    }

    private VenuePreviewDto computeVenueSummary(String venue, boolean hasExclude, UUID excludeId) {
        if (venue == null || venue.isBlank()) {
            return null;
        }
        String trimmed = venue.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        int commaIdx = lower.indexOf(',');
        String primary = commaIdx > 0 ? lower.substring(0, commaIdx).trim() : lower;
        if (primary.isEmpty()) {
            primary = lower;
        }
        List<MatchEntity> matches = matchRepository.findRecentPublicByVenue(
                lower, primary, hasExclude, excludeId, PageRequest.of(0, ARCHIVE_WINDOW)
        );
        int batFirstWins = 0;
        int chasingWins = 0;
        for (MatchEntity m : matches) {
            if (m.getOutcomeType() == MatchOutcomeType.WIN && m.getWinnerTeam() != null && m.getBattingFirstTeam() != null) {
                if (m.getWinnerTeam().trim().equalsIgnoreCase(m.getBattingFirstTeam().trim())) {
                    batFirstWins++;
                } else {
                    chasingWins++;
                }
            }
        }
        String summary = matches.isEmpty()
                ? "No archived matches recorded at " + venue.trim() + " yet."
                : matches.size() + " archived matches · Batting first won " + batFirstWins + ", chasing won " + chasingWins;
        return new VenuePreviewDto(venue.trim(), matches.size(), batFirstWins, chasingWins, summary);
    }

    private static boolean hasTeamRates(TeamFormPreviewDto a, TeamFormPreviewDto b) {
        return a.matchesEvaluated() > 0 && b.matchesEvaluated() > 0;
    }

    private static double relativeFormShare(TeamFormPreviewDto a, TeamFormPreviewDto b) {
        double rateA = (a.wins() + 0.5 * a.drawsOrNoResult()) / Math.max(1, a.matchesEvaluated());
        double rateB = (b.wins() + 0.5 * b.drawsOrNoResult()) / Math.max(1, b.matchesEvaluated());
        double total = rateA + rateB;
        return total > 0.0 ? rateA / total : 0.5;
    }

    public record TeamFormPreviewDto(
            String teamName,
            List<String> recentForm,
            int wins,
            int losses,
            int drawsOrNoResult,
            int matchesEvaluated
    ) {
    }

    public record HeadToHeadPreviewDto(
            int totalMatches,
            int teamAWins,
            int teamBWins,
            int drawsOrNoResult,
            String summary
    ) {
    }

    public record VenuePreviewDto(
            String venueName,
            int archivedMatches,
            int battingFirstWins,
            int chasingWins,
            String summary
    ) {
    }

    public record MatchPreviewDto(
            String matchId,
            String matchSource,
            String teamA,
            String teamB,
            String format,
            String venue,
            boolean hasArchiveData,
            String status,
            String statusMessage,
            TeamFormPreviewDto teamAForm,
            TeamFormPreviewDto teamBForm,
            HeadToHeadPreviewDto headToHead,
            VenuePreviewDto venueSummary,
            Double teamAWinOutlookPercent,
            Double teamBWinOutlookPercent,
            String outlookBasis,
            String dataSource
    ) {
    }
}
