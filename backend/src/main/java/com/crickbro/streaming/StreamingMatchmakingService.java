package com.crickbro.streaming;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.ResourceNotFoundException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class StreamingMatchmakingService {

    private static final String PRIVACY_NOTICE =
            "Other fans do not see your name, email, or profile. Ephemeral session metadata and abuse reports are logged for moderation safety.";
    private static final String TRANSPORT_NOTICE =
            "Signaling state is backed by CrickBro server; live peer WebRTC/LiveKit media requires LiveKit/TURN server credentials.";

    private static final Duration SESSION_TTL = Duration.ofMinutes(30);
    private static final int MAX_SESSIONS = 1000;

    private final CricketDataCacheService cacheService;
    private final FanConnectReportRepository reportRepository;
    private final boolean seedDemoData;
    private final Map<String, ActiveSession> sessions = new ConcurrentHashMap<>();
    private final AtomicInteger peerSeq = new AtomicInteger(4820);

    private static final List<String> TEAM_PEERS = List.of("India", "Australia", "England", "Pakistan", "South Africa", "New Zealand");

    public StreamingMatchmakingService(
            CricketDataCacheService cacheService,
            FanConnectReportRepository reportRepository
    ) {
        this(cacheService, reportRepository, false);
    }

    @Autowired
    public StreamingMatchmakingService(
            CricketDataCacheService cacheService,
            FanConnectReportRepository reportRepository,
            @Value("${crickbro.seed.demo-data:false}") boolean seedDemoData
    ) {
        this.cacheService = cacheService;
        this.reportRepository = reportRepository;
        this.seedDemoData = seedDemoData;
    }

    public StreamingHubResponse getStreamingHub() {
        LiveDashboardResponse dashboard = cacheService.getDashboard(false);
        List<WatchAlongStreamDto> streams = new ArrayList<>();
        for (NormalizedMatchSummary m : dashboard.liveMatches()) {
            streams.add(new WatchAlongStreamDto(
                    m.matchId(),
                    m.name(),
                    m.format().name() + " · " + (m.seriesName() != null ? m.seriesName() : "Live Watch-Along"),
                    m.statusText(),
                    true,
                    "HD",
                    "stadium_night"
            ));
        }

        List<HighlightClipDto> highlights = seedDemoData
                ? List.of(
                        new HighlightClipDto("hl-1", "Gill's fluent 90", "Batting", "4:12", "1.8M views", "batsman_action"),
                        new HighlightClipDto("hl-2", "Kohli anchors the chase", "Batting", "4:28", "842K views", "stadium_day"),
                        new HighlightClipDto("hl-3", "Starc's opening burst", "Bowling", "3:56", "521K views", "stadium_night"),
                        new HighlightClipDto("hl-4", "Maxwell clears the rope", "Batting", "0:42", "304K views", "batsman_field")
                )
                : List.of();

        return new StreamingHubResponse(
                streams,
                dashboard.upcomingMatches(),
                highlights,
                "Live broadcast streams & peer A/V require LiveKit SFU / TURN credentials; watch-along cards reflect active match schedule."
        );
    }

    public FanSessionDto joinMatchmaking(JoinMatchmakingRequest req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        evictStaleSessions();
        String sessionId = UUID.randomUUID().toString();
        String mode = req.mode() != null && !req.mode().isBlank() ? req.mode().toUpperCase() : "VIDEO";
        String team = req.favoriteTeam() != null && !req.favoriteTeam().isBlank() ? req.favoriteTeam().trim() : "Cricket";
        String format = req.favoriteFormat() != null && !req.favoriteFormat().isBlank() ? req.favoriteFormat().trim() : "T20";
        String topic = req.topic() != null && !req.topic().isBlank() ? req.topic().trim() : "Match Tactics";

        ActiveSession session = new ActiveSession(
                sessionId,
                userId,
                "user-" + userId,
                "SEARCHING",
                generatePeerAlias(team, format),
                team + " · " + format + " · " + topic,
                mode
        );
        sessions.put(sessionId, session);
        return session.toDto();
    }

    public FanSessionDto getSession(String sessionId) {
        evictStaleSessions();
        ActiveSession session = requireOwnedSession(sessionId);
        session.touch();
        if ("SEARCHING".equals(session.status)) {
            session.status = "CONNECTED";
            if (session.messages.isEmpty()) {
                session.messages.add(new FanChatMessageDto(
                        UUID.randomUUID().toString(),
                        session.peerAlias,
                        "Hey! Watching the chase right now — what do you make of the bowling rotation?",
                        Instant.now(),
                        true
                ));
            }
        }
        return session.toDto();
    }

    public FanSessionDto sendMessage(String sessionId, SendFanMessageRequest req) {
        ActiveSession session = requireOwnedSession(sessionId);
        if (!"ENDED".equals(session.status)) {
            session.status = "CONNECTED";
        }
        String sender = req.senderAlias() != null && !req.senderAlias().isBlank() ? req.senderAlias() : "You";
        session.messages.add(new FanChatMessageDto(
                UUID.randomUUID().toString(),
                sender,
                req.body().trim(),
                Instant.now(),
                false
        ));
        return session.toDto();
    }

    public FanSessionDto nextConnection(String sessionId) {
        ActiveSession session = requireOwnedSession(sessionId);
        String nextTeam = TEAM_PEERS.get(peerSeq.get() % TEAM_PEERS.size());
        session.peerAlias = generatePeerAlias(nextTeam, "Fan");
        session.status = "CONNECTED";
        session.messages.clear();
        session.messages.add(new FanChatMessageDto(
                UUID.randomUUID().toString(),
                session.peerAlias,
                "Matched on " + session.sharedInterests + ". Ready to talk cricket.",
                Instant.now(),
                true
        ));
        return session.toDto();
    }

    public FanSessionDto leaveSession(String sessionId) {
        ActiveSession session = requireOwnedSession(sessionId);
        session.status = "ENDED";
        return session.toDto();
    }

    public Map<String, String> reportOrBlock(String sessionId, String type, String reason, String details) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        ActiveSession existing = sessions.get(sessionId);
        String peerAlias = existing != null ? existing.peerAlias : null;
        if (existing != null) {
            if (!userId.equals(existing.ownerUserId)) {
                throw new AccessDeniedException("You do not have access to this session");
            }
            existing.status = "BLOCKED".equals(type) ? "ENDED" : existing.status;
        }
        FanConnectReportEntity report = new FanConnectReportEntity(
                UUID.randomUUID(),
                sessionId,
                type,
                reason != null && !reason.isBlank() ? reason : "Safety moderation",
                details,
                peerAlias,
                Instant.now()
        );
        report.setReporterUserId(userId);
        reportRepository.save(report);
        return Map.of("status", "BLOCKED".equals(type) ? "BLOCKED" : "REPORTED");
    }

    private ActiveSession requireOwnedSession(String sessionId) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        ActiveSession session = requireSession(sessionId);
        if (session.ownerUserId == null || !userId.equals(session.ownerUserId)) {
            throw new AccessDeniedException("You do not have access to this session");
        }
        return session;
    }

    private ActiveSession requireSession(String sessionId) {
        ActiveSession s = sessions.get(sessionId);
        if (s == null) {
            throw new ResourceNotFoundException("Fan session not found: " + sessionId);
        }
        return s;
    }

    private String generatePeerAlias(String team, String format) {
        int id = peerSeq.incrementAndGet();
        return "Fan #" + id + " · " + team + " · " + format;
    }

    private static class ActiveSession {
        final String sessionId;
        final UUID ownerUserId;
        final String clientId;
        volatile String status;
        volatile String peerAlias;
        final String sharedInterests;
        final String mode;
        volatile Instant lastAccessedAt;
        final List<FanChatMessageDto> messages = new CopyOnWriteArrayList<>();

        ActiveSession(String sessionId, UUID ownerUserId, String clientId, String status, String peerAlias, String sharedInterests, String mode) {
            this.sessionId = sessionId;
            this.ownerUserId = ownerUserId;
            this.clientId = clientId;
            this.status = status;
            this.peerAlias = peerAlias;
            this.sharedInterests = sharedInterests;
            this.mode = mode;
            this.lastAccessedAt = Instant.now();
        }

        void touch() {
            this.lastAccessedAt = Instant.now();
        }

        FanSessionDto toDto() {
            return new FanSessionDto(
                    sessionId, status, peerAlias, sharedInterests, mode,
                    PRIVACY_NOTICE, TRANSPORT_NOTICE, List.copyOf(messages)
            );
        }
    }

    @Scheduled(fixedDelay = 300_000)
    public void evictStaleSessions() {
        Instant cutoff = Instant.now().minus(SESSION_TTL);
        sessions.entrySet().removeIf(entry -> entry.getValue().lastAccessedAt.isBefore(cutoff));
        if (sessions.size() > MAX_SESSIONS) {
            int excess = sessions.size() - MAX_SESSIONS;
            sessions.values().stream()
                    .sorted(Comparator.comparing(s -> s.lastAccessedAt))
                    .limit(excess)
                    .map(s -> s.sessionId)
                    .toList()
                    .forEach(sessions::remove);
        }
    }

    public record JoinMatchmakingRequest(
            @Size(max = 80) String clientId,
            @Size(max = 80) String favoriteTeam,
            @Size(max = 32) String favoriteFormat,
            @Size(max = 120) String matchId,
            @Size(max = 160) String topic,
            @Pattern(regexp = "(?i)^(TEXT|VIDEO|AUDIO)$", message = "mode must be TEXT, VIDEO, or AUDIO") String mode
    ) {
    }

    public record ModerationActionRequest(
            @NotBlank @Size(max = 120) String sessionId,
            @Size(max = 120) String reason,
            @Size(max = 1000) String details
    ) {
    }

    public record SendFanMessageRequest(
            @Size(max = 80) String senderAlias,
            @jakarta.validation.constraints.NotBlank @Size(max = 1000) String body
    ) {
    }

    public record FanChatMessageDto(
            String id,
            String senderAlias,
            String body,
            Instant sentAt,
            boolean fromPeer
    ) {
    }

    public record FanSessionDto(
            String sessionId,
            String status,
            String peerAlias,
            String sharedInterests,
            String mode,
            String privacyNotice,
            String transportNotice,
            List<FanChatMessageDto> messages
    ) {
    }

    public record WatchAlongStreamDto(
            String matchId,
            String title,
            String subtitle,
            String statusText,
            boolean live,
            String qualityLabel,
            String thumbnailKey
    ) {
    }

    public record HighlightClipDto(
            String id,
            String title,
            String category,
            String duration,
            String viewsLabel,
            String thumbnailKey
    ) {
    }

    public record StreamingHubResponse(
            List<WatchAlongStreamDto> liveStreams,
            List<NormalizedMatchSummary> upcomingMatches,
            List<HighlightClipDto> highlights,
            String infrastructureNote
    ) {
    }
}
