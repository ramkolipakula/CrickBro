package com.crickbro.ai;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.historical.PlayerMatchupService.PlayerMatchupReport;
import com.crickbro.intelligence.BallInsightService;
import com.crickbro.intelligence.BallInsightService.BallInsightReport;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.crickbro.intelligence.MatchIntelligenceService;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.MatchService;
import com.crickbro.service.ResourceNotFoundException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AiCompanionService {

    private static final Logger log = LoggerFactory.getLogger(AiCompanionService.class);
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private static final TypeReference<List<String>> LIST_STRING = new TypeReference<>() {
    };
    private static final String HONESTY_NOTE =
            "Grounded in CrickBro's match engine, probability model, and Cricsheet archive. External LLM API key is not configured on this server.";

    private final AiConversationRepository conversationRepo;
    private final AiMessageRepository messageRepo;
    private final MatchIntelligenceService intelligenceService;
    private final BallInsightService ballInsightService;
    private final PlayerMatchupService matchupService;
    private final CricketDataCacheService cacheService;
    private final MatchService matchService;
    private final ObjectMapper objectMapper;

    public AiCompanionService(
            AiConversationRepository conversationRepo,
            AiMessageRepository messageRepo,
            MatchIntelligenceService intelligenceService,
            BallInsightService ballInsightService,
            PlayerMatchupService matchupService,
            CricketDataCacheService cacheService,
            MatchService matchService,
            ObjectMapper objectMapper
    ) {
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.intelligenceService = intelligenceService;
        this.ballInsightService = ballInsightService;
        this.matchupService = matchupService;
        this.cacheService = cacheService;
        this.matchService = matchService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<AiConversationSummaryDto> listConversations() {
        return listConversations(0, MAX_PAGE_SIZE).getContent();
    }

    @Transactional(readOnly = true)
    public Page<AiConversationSummaryDto> listConversations(int page, int size) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return conversationRepo.findByOwnerUserIdOrderByUpdatedAtDesc(userId, PageRequest.of(safePage, safeSize))
                .map(c -> new AiConversationSummaryDto(
                        c.getId(), c.getTitle(), c.getMatchId(), c.getMatchSource(),
                        c.getPlayerContext(), c.getUpdatedAt()));
    }

    @Transactional
    public AiConversationDetailDto createConversation(CreateConversationRequest req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        Instant now = Instant.now();
        String title = req.title() != null && !req.title().isBlank() ? req.title().trim() : "New cricket briefing";
        AiConversationEntity conv = new AiConversationEntity(
                UUID.randomUUID(), title, req.matchId(), req.matchSource(), req.playerContext(), now, now);
        conv.setOwnerUserId(userId);
        conversationRepo.save(conv);
        return getConversation(conv.getId());
    }

    @Transactional(readOnly = true)
    public AiConversationDetailDto getConversation(UUID id) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        AiConversationEntity conv = conversationRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + id));
        if (conv.getOwnerUserId() == null || !userId.equals(conv.getOwnerUserId())) {
            throw new AccessDeniedException("You do not have access to this conversation");
        }
        List<AiMessageDto> msgs = messageRepo.findByConversationIdOrderByCreatedAtAsc(id).stream()
                .map(m -> new AiMessageDto(
                        m.getId(), m.getRole(), m.getHeadline(), m.getContent(),
                        m.getKeyFactor(), parseBullets(m.getEvidenceBulletsJson()),
                        m.getResponseMode(), m.getCreatedAt()))
                .toList();
        return new AiConversationDetailDto(
                conv.getId(), conv.getTitle(), conv.getMatchId(), conv.getMatchSource(),
                conv.getPlayerContext(), msgs, HONESTY_NOTE, conv.getUpdatedAt());
    }

    @Transactional
    public AiChatResponseDto chat(AiChatRequest req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        Instant now = Instant.now();
        AiConversationEntity conv;
        if (req.conversationId() != null) {
            conv = conversationRepo.findById(req.conversationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + req.conversationId()));
            if (conv.getOwnerUserId() == null || !userId.equals(conv.getOwnerUserId())) {
                throw new AccessDeniedException("You do not have access to this conversation");
            }
        } else {
            conv = new AiConversationEntity(
                    UUID.randomUUID(),
                    summarizeTitle(req.prompt()),
                    req.matchId(),
                    req.matchSource(),
                    req.playerName(),
                    now,
                    now
            );
            conv.setOwnerUserId(userId);
        }
        if (req.matchId() != null) conv.setMatchId(req.matchId());
        if (req.matchSource() != null) conv.setMatchSource(req.matchSource());
        if (req.playerName() != null) conv.setPlayerContext(req.playerName());
        conv.setUpdatedAt(now);
        conversationRepo.save(conv);

        AiMessageEntity userMsg = new AiMessageEntity(
                UUID.randomUUID(), conv.getId(), "USER", null, req.prompt().trim(), null, "[]", "USER", now);
        messageRepo.save(userMsg);

        GroundedAnswer grounded = buildGroundedAnswer(req, conv);
        AiMessageEntity assistantMsg = new AiMessageEntity(
                UUID.randomUUID(), conv.getId(), "ASSISTANT",
                grounded.headline(), grounded.answer(), grounded.keyFactor(),
                writeBullets(grounded.bullets()), grounded.responseMode(), Instant.now());
        messageRepo.save(assistantMsg);

        return new AiChatResponseDto(
                conv.getId(),
                conv.getTitle(),
                grounded.headline(),
                grounded.answer(),
                grounded.keyFactor(),
                grounded.bullets(),
                grounded.responseMode(),
                HONESTY_NOTE,
                assistantMsg.getCreatedAt()
        );
    }

    private GroundedAnswer buildGroundedAnswer(AiChatRequest req, AiConversationEntity conv) {
        String matchId = req.matchId() != null ? req.matchId() : conv.getMatchId();
        String source = req.matchSource() != null ? req.matchSource() : conv.getMatchSource();
        String prompt = req.prompt().trim();
        String lower = prompt.toLowerCase(Locale.ROOT);

        List<String> bullets = new ArrayList<>();
        String headline = "CrickBro tactical read";
        String keyFactor = "Grounded in CrickBro live & archived match telemetry.";
        StringBuilder answer = new StringBuilder();

        if (matchId != null && !matchId.isBlank()) {
            try {
                BallInsightReport ball = null;
                TacticalIntelligenceReport intel = null;
                if ("LOCAL".equalsIgnoreCase(source)) {
                    UUID uuid = UUID.fromString(matchId);
                    ball = ballInsightService.analyzeLocalMatch(uuid, null, null);
                    intel = intelligenceService.analyzeLocalMatch(uuid);
                } else {
                    ball = ballInsightService.analyzeLiveMatch(matchId, null, null, null);
                    intel = intelligenceService.analyzeLiveMatch(matchId);
                }

                if (ball != null && intel != null) {
                    headline = ball.headline();
                    bullets.add("Score: " + ball.runs() + "/" + ball.wickets() + " (" + ball.overLabel() + " ov)");
                    if (ball.runsRequired() != null && ball.ballsRemaining() != null) {
                        bullets.add("Chase: Need " + ball.runsRequired() + " off " + ball.ballsRemaining()
                                + " balls (RRR " + (ball.requiredRunRate() != null ? ball.requiredRunRate() : "-") + ")");
                    }
                    bullets.add(String.format(Locale.US, "Win probability: Batting %.1f%% · Bowling %.1f%%",
                            ball.battingWinProbability(), ball.bowlingWinProbability()));

                    if (lower.contains("why") || lower.contains("ball") || lower.contains("important")) {
                        answer.append(ball.whyThisBallMatters());
                    } else if (lower.contains("next") || lower.contains("should") || lower.contains("tactic")) {
                        answer.append(intel.tacticalExplanation());
                        if (!ball.mostProbableMoves().isEmpty()) {
                            var topMove = ball.mostProbableMoves().get(0);
                            answer.append(" Top tactical move: ").append(topMove.title())
                                    .append(" — ").append(topMove.reasoning());
                        }
                    } else if (lower.contains("win") || lower.contains("probability")) {
                        answer.append(String.format(Locale.US,
                                "Current win probability stands at %.1f%% for the batting side and %.1f%% for the bowling side. ",
                                ball.battingWinProbability(), ball.bowlingWinProbability()));
                        answer.append(intel.winProbability().modelNote());
                    } else {
                        answer.append(ball.whyThisBallMatters()).append(" ").append(intel.tacticalExplanation());
                    }

                    if (intel.keyOver() != null) {
                        keyFactor = "Key over focus · Over " + intel.keyOver().overNumber()
                                + " (" + intel.keyOver().projectedBowler() + ", ~"
                                + intel.keyOver().expectedRuns() + " exp runs)";
                    }
                    return new GroundedAnswer(headline, answer.toString().trim(), keyFactor, bullets, "GROUNDED_ENGINE");
                }
            } catch (AccessDeniedException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("AI companion match telemetry lookup failed for matchId={} source={}: {}", matchId, source, ex.getMessage());
                bullets.add("Match telemetry lookup unavailable for context " + matchId);
                return new GroundedAnswer(
                        "Match telemetry context unavailable",
                        "Live or local match telemetry for context '" + matchId + "' is currently unavailable. Verify the match ID and source before retrying.",
                        "Fallback diagnostic · Requested match telemetry unavailable.",
                        bullets,
                        "GROUNDED_DEGRADED"
                );
            }
        }

        if (req.playerName() != null && !req.playerName().isBlank() && req.bowlerName() != null && !req.bowlerName().isBlank()) {
            try {
                PlayerMatchupReport h2h = matchupService.analyzeMatchup(req.playerName(), req.bowlerName(), null, null, null, null, null);
                headline = h2h.resolvedBatterName() + " vs " + h2h.resolvedBowlerName();
                bullets.add("Runs: " + h2h.runs() + " (" + h2h.ballsFaced() + " balls)");
                bullets.add("Dismissals: " + h2h.dismissals() + " · SR " + h2h.strikeRate());
                bullets.add("Dot ball %: " + h2h.dotBallPercentage() + "%");
                keyFactor = h2h.coverage().appliedFiltersDescription();
                return new GroundedAnswer(headline, h2h.statusMessage(), keyFactor, bullets, "GROUNDED_ENGINE");
            } catch (Exception ex) {
                log.warn("AI companion matchup lookup failed for batter={} bowler={}: {}", req.playerName(), req.bowlerName(), ex.getMessage());
                bullets.add("Matchup lookup unavailable for " + req.playerName() + " vs " + req.bowlerName());
            }
        }

        if (lower.contains("doosra")) {
            headline = "Understanding the doosra";
            answer.append("A doosra is an off-spinner's delivery that spins away from a right-handed batter (from off to leg), the opposite direction of a stock off-break. Released with a rotated wrist and back-of-the-hand seam, it targets batters who pre-commit to playing inside the line.");
            bullets.add("Stock off-break turns into a right-hander; doosra turns away");
            bullets.add("Tactical risk: edge to slip or stumping when batter drives against the spin");
            keyFactor = "Tactical cue · Watch the bowler's wrist angle at release.";
        } else if (lower.contains("compare") || lower.contains("matchup")) {
            headline = "Player comparison requires archive or live matchup context";
            answer.append("Select a live or archived match context (or open Match Centre -> Insights -> Batter vs Bowler) to inspect verified Cricsheet head-to-head runs, strike rate, dot-ball percentage, and dismissal breakdown.");
            bullets.add("Cricsheet delivery-level matchups prevent fabricated career numbers");
            keyFactor = "Context tip · Attach a match or player pair above.";
        } else {
            headline = "CrickBro match intelligence ready";
            answer.append("Attach any live or archived match context above to inspect required run rate math, win probability swings, bowling quotas, and Why This Ball Matters breakdowns computed directly by the CrickBro backend engine.");
            bullets.add("Live matches pull from CricketData.org server cache");
            bullets.add("Historical queries match against imported Cricsheet archives");
            keyFactor = "Select a match context above for live delivery telemetry.";
        }

        return new GroundedAnswer(headline, answer.toString(), keyFactor, bullets, "GROUNDED_ENGINE");
    }

    private static String summarizeTitle(String prompt) {
        String clean = prompt.trim().replaceAll("\\s+", " ");
        return clean.length() > 48 ? clean.substring(0, 45) + "..." : clean;
    }

    private List<String> parseBullets(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, LIST_STRING);
        } catch (Exception e) {
            return List.of();
        }
    }

    private String writeBullets(List<String> bullets) {
        try {
            return objectMapper.writeValueAsString(bullets);
        } catch (Exception e) {
            return "[]";
        }
    }

    private record GroundedAnswer(String headline, String answer, String keyFactor, List<String> bullets, String responseMode) {
    }

    public record CreateConversationRequest(
            @Size(max = 160) String title,
            @Size(max = 120) String matchId,
            @Size(max = 32) String matchSource,
            @Size(max = 120) String playerContext
    ) {
    }

    public record AiChatRequest(
            UUID conversationId,
            @jakarta.validation.constraints.NotBlank @Size(max = 2000) String prompt,
            @Size(max = 120) String matchId,
            @Size(max = 32) String matchSource,
            @Size(max = 120) String playerName,
            @Size(max = 120) String bowlerName
    ) {
    }

    public record AiMessageDto(
            UUID id,
            String role,
            String headline,
            String content,
            String keyFactor,
            List<String> evidenceBullets,
            String responseMode,
            Instant createdAt
    ) {
    }

    public record AiConversationSummaryDto(
            UUID id,
            String title,
            String matchId,
            String matchSource,
            String playerContext,
            Instant updatedAt
    ) {
    }

    public record AiConversationDetailDto(
            UUID id,
            String title,
            String matchId,
            String matchSource,
            String playerContext,
            List<AiMessageDto> messages,
            String honestyNote,
            Instant updatedAt
    ) {
    }

    public record AiChatResponseDto(
            UUID conversationId,
            String title,
            String headline,
            String answer,
            String keyFactor,
            List<String> evidenceBullets,
            String responseMode,
            String honestyNote,
            Instant createdAt
    ) {
    }
}
