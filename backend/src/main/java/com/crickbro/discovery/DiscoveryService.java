package com.crickbro.discovery;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.historical.PlayerDirectoryService;
import com.crickbro.historical.PlayerDirectoryService.PlayerCandidate;
import com.crickbro.historical.PlayerDirectoryService.ResolutionResult;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.security.CurrentUserContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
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

    private final CricketDataCacheService cacheService;
    private final MatchRepository matchRepository;
    private final BallEventRepository ballEventRepository;
    private final PlayerDirectoryService playerDirectoryService;
    private final UserPreferenceRepository preferenceRepository;
    private final UserProfileRepository userProfileRepository;
    private final ObjectMapper objectMapper;

    public DiscoveryService(
            CricketDataCacheService cacheService,
            MatchRepository matchRepository,
            BallEventRepository ballEventRepository,
            PlayerDirectoryService playerDirectoryService,
            UserPreferenceRepository preferenceRepository,
            UserProfileRepository userProfileRepository,
            ObjectMapper objectMapper
    ) {
        this.cacheService = cacheService;
        this.matchRepository = matchRepository;
        this.ballEventRepository = ballEventRepository;
        this.playerDirectoryService = playerDirectoryService;
        this.preferenceRepository = preferenceRepository;
        this.userProfileRepository = userProfileRepository;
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
        UUID userUuid = currentUser.orElse(UUID.fromString("00000000-0000-0000-0000-000000000000"));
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
        String clean = name != null ? name.trim() : "";
        String lower = clean.toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) {
            return new PlayerProfileDto(
                    "", "No archived innings recorded yet", false,
                    0, 0, 0, 0.0, 0.0, 0, 0, 0, 0, 0.0, List.of(), "NO_ARCHIVE_DATA"
            );
        }

        ResolutionResult resolution = playerDirectoryService.resolvePlayer(clean);
        Set<UUID> resolvedPlayerIds = new LinkedHashSet<>();
        Set<String> exactLowerNames = new LinkedHashSet<>();
        exactLowerNames.add(lower);

        if (resolution.resolved() != null) {
            PlayerCandidate resolved = resolution.resolved();
            resolvedPlayerIds.add(resolved.playerId());
            if (resolved.canonicalName() != null && !resolved.canonicalName().isBlank()) {
                exactLowerNames.add(resolved.canonicalName().trim().toLowerCase(Locale.ROOT));
            }
            if (resolved.displayName() != null && !resolved.displayName().isBlank()) {
                exactLowerNames.add(resolved.displayName().trim().toLowerCase(Locale.ROOT));
            }
        }
        for (String matched : resolution.matchedNames()) {
            if (matched != null && !matched.isBlank()) {
                exactLowerNames.add(matched.trim().toLowerCase(Locale.ROOT));
            }
        }

        boolean allowSubstring = resolvedPlayerIds.isEmpty();
        String substringTerm = allowSubstring ? lower : "";
        List<BallEventEntity> matchingDeliveries = resolvedPlayerIds.isEmpty()
                ? ballEventRepository.findCanonicalDeliveriesForPlayerNames(exactLowerNames, substringTerm)
                : ballEventRepository.findCanonicalDeliveriesForPlayer(resolvedPlayerIds, exactLowerNames, substringTerm);

        Set<UUID> matchIds = new LinkedHashSet<>();
        int runs = 0;
        int balls = 0;
        int fours = 0;
        int sixes = 0;
        int outs = 0;
        int wickets = 0;
        int bowledBalls = 0;
        int runsConceded = 0;
        Map<UUID, Integer> runsPerMatch = new LinkedHashMap<>();

        for (BallEventEntity b : matchingDeliveries) {
            boolean isBat = (b.getBatterPlayerId() != null && resolvedPlayerIds.contains(b.getBatterPlayerId()))
                    || matchesPlayerName(b.getBatter(), exactLowerNames, lower, allowSubstring);
            boolean isBowl = (b.getBowlerPlayerId() != null && resolvedPlayerIds.contains(b.getBowlerPlayerId()))
                    || matchesPlayerName(b.getBowler(), exactLowerNames, lower, allowSubstring);
            boolean isDismissed = b.isWicket() && (
                    (b.getDismissedPlayerId() != null && resolvedPlayerIds.contains(b.getDismissedPlayerId()))
                            || matchesPlayerName(b.getDismissedBatter(), exactLowerNames, lower, allowSubstring)
            );
            if (!isBat && !isBowl && !isDismissed) continue;

            matchIds.add(b.getMatchId());
            if (isBat) {
                runs += b.getBatterRuns();
                if (!"WIDE".equalsIgnoreCase(b.getExtraType().name())) {
                    balls++;
                }
                if (b.getBatterRuns() == 4) fours++;
                if (b.getBatterRuns() == 6) sixes++;
                runsPerMatch.merge(b.getMatchId(), b.getBatterRuns(), Integer::sum);
            }
            if (isDismissed && (b.getDismissalType() == null || b.getDismissalType().countsAsTeamWicket())) {
                outs++;
            }
            if (isBowl) {
                if (b.isLegalDelivery()) bowledBalls++;
                runsConceded += b.getBatterRuns() + b.getWidesRuns() + b.getNoballsRuns();
                if (b.isWicket() && b.getDismissalType() != null && b.getDismissalType().creditsBowler()) {
                    wickets++;
                }
            }
        }

        double sr = balls > 0 ? Math.round((runs * 10000.0) / balls) / 100.0 : 0.0;
        Double avg = outs > 0 ? Math.round((runs * 100.0) / outs) / 100.0 : null;
        int highest = runsPerMatch.values().stream().mapToInt(Integer::intValue).max().orElse(0);

        List<PlayerInningsScoreDto> recentScores = new ArrayList<>();
        if (!runsPerMatch.isEmpty()) {
            List<MatchEntity> battedMatches = new ArrayList<>(matchRepository.findAllById(runsPerMatch.keySet()));
            battedMatches.sort(Comparator
                    .comparing(MatchEntity::getMatchDate, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(MatchEntity::getCreatedAt, Comparator.reverseOrder()));
            for (MatchEntity m : battedMatches) {
                if (runsPerMatch.containsKey(m.getId())) {
                    recentScores.add(new PlayerInningsScoreDto(
                            runsPerMatch.get(m.getId()),
                            m.getTeamA() + " vs " + m.getTeamB(),
                            m.getFormat().name()
                    ));
                    if (recentScores.size() >= 5) break;
                }
            }
        }

        boolean hasData = !matchIds.isEmpty();
        return new PlayerProfileDto(
                clean,
                hasData ? "Archived Cricsheet Player" : "No archived innings recorded yet",
                hasData,
                matchIds.size(),
                runs,
                balls,
                avg,
                sr,
                fours,
                sixes,
                highest,
                wickets,
                bowledBalls > 0 ? Math.round((runsConceded * 600.0) / bowledBalls) / 100.0 : 0.0,
                recentScores,
                hasData ? "CRICSHEET_ARCHIVE" : "NO_ARCHIVE_DATA"
        );
    }

    private static boolean matchesPlayerName(
            String candidate,
            Set<String> exactLowerNames,
            String cleanLower,
            boolean allowSubstring
    ) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        String norm = candidate.trim().toLowerCase(Locale.ROOT);
        if (exactLowerNames.contains(norm)) {
            return true;
        }
        return allowSubstring && !cleanLower.isEmpty() && norm.contains(cleanLower);
    }

    @Transactional(readOnly = true)
    public TeamProfileDto getTeamProfile(String teamName) {
        String clean = teamName != null ? teamName.trim() : "";
        String lower = clean.toLowerCase(Locale.ROOT);
        int wins = 0;
        int losses = 0;
        int noResult = 0;
        List<String> form = new ArrayList<>();
        List<SearchMatchHit> fixtures = new ArrayList<>();

        Optional<UUID> currentUser = CurrentUserContext.currentUserId();
        UUID userUuid = currentUser.orElse(UUID.fromString("00000000-0000-0000-0000-000000000000"));
        if (!lower.isEmpty()) {
            for (MatchEntity m : matchRepository.findVisibleByTeamKeywordOrderByCreatedAtDesc(
                    lower, currentUser.isPresent(), userUuid, PageRequest.of(0, 50))) {
                boolean visible = "PUBLIC".equalsIgnoreCase(m.getVisibility())
                        || (currentUser.isPresent() && currentUser.get().equals(m.getCreatedByUserId()));
                if (!visible) continue;
                boolean matchesTeam = m.getTeamA().toLowerCase(Locale.ROOT).contains(lower)
                        || m.getTeamB().toLowerCase(Locale.ROOT).contains(lower);
                if (!matchesTeam) continue;
                fixtures.add(new SearchMatchHit(
                        m.getId().toString(),
                        "LOCAL",
                        m.getTeamA() + " vs " + m.getTeamB(),
                        m.getFormat().name(),
                        m.getResultSummary() != null ? m.getResultSummary() : m.getOutcomeType().name()
                ));
                if (m.getOutcomeType() == MatchOutcomeType.WIN && m.getWinnerTeam() != null) {
                    if (m.getWinnerTeam().toLowerCase(Locale.ROOT).contains(lower)) {
                        wins++;
                        if (form.size() < 5) form.add("W");
                    } else {
                        losses++;
                        if (form.size() < 5) form.add("L");
                    }
                } else if (m.getOutcomeType() == MatchOutcomeType.DRAW || m.getOutcomeType() == MatchOutcomeType.TIE || m.getOutcomeType() == MatchOutcomeType.NO_RESULT) {
                    noResult++;
                    if (form.size() < 5) form.add("N");
                }
            }
        }

        LiveDashboardResponse dash = cacheService.getDashboard(false);
        for (NormalizedMatchSummary s : dash.upcomingMatches()) {
            if (s.name().toLowerCase(Locale.ROOT).contains(lower)) {
                fixtures.add(new SearchMatchHit(s.matchId(), "LIVE", s.name(), s.format().name(), s.statusText()));
            }
        }

        return new TeamProfileDto(
                clean,
                abbreviate(clean),
                wins,
                losses,
                noResult,
                form,
                fixtures.stream().limit(10).toList(),
                !fixtures.isEmpty()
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

    private static String normalizeClient(String clientId) {
        return clientId != null && !clientId.isBlank() ? clientId.trim() : "default-client";
    }

    private static String abbreviate(String name) {
        if (name.isBlank()) return "TM";
        String[] parts = name.split("\\s+");
        if (parts.length == 1) return name.substring(0, Math.min(3, name.length())).toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty() && sb.length() < 4) sb.append(Character.toUpperCase(p.charAt(0)));
        }
        return sb.toString();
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
            String dataSource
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
            boolean hasArchiveData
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
