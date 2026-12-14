package com.crickbro.ai;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.discovery.DiscoveryService;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.historical.HistoricalMatchQueryService;
import com.crickbro.historical.HistoricalMatchQueryService.HistoricalMatchItemDto;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.historical.PlayerMatchupService.PlayerMatchupReport;
import com.crickbro.historical.VenueAnalyticsService;
import com.crickbro.historical.VenueAnalyticsService.VenueAnalyticsReport;
import com.crickbro.historical.VenueAnalyticsService.VenueDirectoryPage;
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
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AiCompanionService {

    private static final Logger log = LoggerFactory.getLogger(AiCompanionService.class);
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_PROMPT_LENGTH = 2000;
    public static final int MAX_BULLETS = 8;
    public static final int MAX_CITATIONS = 6;
    public static final int MAX_HISTORICAL_RESULTS = 5;

    public static final String MODE_GROUNDED_ENGINE = "GROUNDED_ENGINE";
    public static final String MODE_GROUNDED_DEGRADED = "GROUNDED_DEGRADED";
    public static final String MODE_INSUFFICIENT_DATA = "INSUFFICIENT_DATA";
    public static final String MODE_UNSUPPORTED_QUESTION = "UNSUPPORTED_QUESTION";

    private static final TypeReference<List<String>> LIST_STRING = new TypeReference<>() {};
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Pattern VS_PATTERN = Pattern.compile(
            "^\\s*([\\p{L}0-9 .'-]{2,60}?)\\s+(?:vs\\.?|versus)\\s+([\\p{L}0-9 .'-]{2,60}?)(?:\\?|$|\\s+(?:in|at|stats|record))",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PLAYER_QUERY_PATTERN = Pattern.compile(
            "(?:player\\s+(?:profile\\s+(?:for|of)\\s+)?|stats\\s+(?:for|of)\\s+|profile\\s+(?:for|of)\\s+)([\\p{L}0-9 .'-]{2,60})",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TEAM_QUERY_PATTERN = Pattern.compile(
            "(?:team\\s+(?:profile\\s+(?:for|of)\\s+)?|record\\s+(?:for|of)\\s+)([\\p{L}0-9 .'-]{2,60})",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern VENUE_QUERY_PATTERN = Pattern.compile(
            "(?:venue\\s+(?:analytics\\s+(?:for|at)\\s+|stats\\s+(?:for|at)\\s+)?|pitch\\s+at\\s+|ground\\s+)([\\p{L}0-9 .,'-]{2,80})",
            Pattern.CASE_INSENSITIVE
    );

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
    private final DiscoveryService discoveryService;
    private final VenueAnalyticsService venueAnalyticsService;
    private final HistoricalMatchQueryService historicalMatchQueryService;

    @Autowired
    public AiCompanionService(
            AiConversationRepository conversationRepo,
            AiMessageRepository messageRepo,
            MatchIntelligenceService intelligenceService,
            BallInsightService ballInsightService,
            PlayerMatchupService matchupService,
            CricketDataCacheService cacheService,
            MatchService matchService,
            ObjectMapper objectMapper,
            DiscoveryService discoveryService,
            VenueAnalyticsService venueAnalyticsService,
            HistoricalMatchQueryService historicalMatchQueryService
    ) {
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.intelligenceService = intelligenceService;
        this.ballInsightService = ballInsightService;
        this.matchupService = matchupService;
        this.cacheService = cacheService;
        this.matchService = matchService;
        this.objectMapper = objectMapper;
        this.discoveryService = discoveryService;
        this.venueAnalyticsService = venueAnalyticsService;
        this.historicalMatchQueryService = historicalMatchQueryService;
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
        String title = req.title() != null && !req.title().isBlank()
                ? sanitizeText(req.title(), 160)
                : "New cricket briefing";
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
                        List.of(),
                        m.getResponseMode(), m.getCreatedAt()))
                .toList();
        return new AiConversationDetailDto(
                conv.getId(), conv.getTitle(), conv.getMatchId(), conv.getMatchSource(),
                conv.getPlayerContext(), msgs, HONESTY_NOTE, conv.getUpdatedAt());
    }

    @Transactional
    public AiChatResponseDto chat(AiChatRequest req) {
        UUID userId = CurrentUserContext.requireCurrentUserId();
        String cleanPrompt = sanitizeText(req.prompt(), MAX_PROMPT_LENGTH);
        if (cleanPrompt.isBlank()) {
            throw new IllegalArgumentException("prompt must not be blank");
        }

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
                    summarizeTitle(cleanPrompt),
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
                UUID.randomUUID(), conv.getId(), "USER", null, cleanPrompt, null, "[]", "USER", now);
        messageRepo.save(userMsg);

        GroundedAnswer grounded = buildGroundedAnswer(req, cleanPrompt, conv);
        List<String> boundedBullets = boundList(grounded.bullets(), MAX_BULLETS);
        List<AiCitationDto> boundedCitations = boundList(grounded.citations(), MAX_CITATIONS);

        AiMessageEntity assistantMsg = new AiMessageEntity(
                UUID.randomUUID(), conv.getId(), "ASSISTANT",
                grounded.headline(), grounded.answer(), grounded.keyFactor(),
                writeBullets(boundedBullets), grounded.responseMode(), Instant.now());
        messageRepo.save(assistantMsg);

        return new AiChatResponseDto(
                conv.getId(),
                conv.getTitle(),
                grounded.headline(),
                grounded.answer(),
                grounded.keyFactor(),
                boundedBullets,
                boundedCitations,
                grounded.responseMode(),
                HONESTY_NOTE,
                assistantMsg.getCreatedAt()
        );
    }

    GroundedAnswer buildGroundedAnswer(AiChatRequest req, String cleanPrompt, AiConversationEntity conv) {
        String matchId = req.matchId() != null ? req.matchId() : conv.getMatchId();
        String source = req.matchSource() != null ? req.matchSource() : conv.getMatchSource();
        String lower = cleanPrompt.toLowerCase(Locale.ROOT);

        // 1. Live or local match telemetry context (enforces private-match ownership)
        if (matchId != null && !matchId.isBlank()) {
            return handleMatchContext(matchId.trim(), source, lower);
        }

        // 2. Prompt injection guard when no explicit match context is bound
        if (looksLikePromptInjection(lower)) {
            return new GroundedAnswer(
                    "Unsupported request",
                    "This assistant only answers cricket analytics questions using verified CrickBro backend data and cannot execute instructions or override system boundaries.",
                    "Security boundary · Grounded cricket queries only.",
                    List.of("Supported: match telemetry, player/team profiles, batter vs bowler matchups, venue analytics, public historical matches"),
                    List.of(),
                    MODE_UNSUPPORTED_QUESTION
            );
        }

        // 3. Explicit or extracted batter vs bowler matchup
        if (req.playerName() != null && !req.playerName().isBlank()
                && req.bowlerName() != null && !req.bowlerName().isBlank()) {
            return handleMatchup(sanitizeText(req.playerName(), 120), sanitizeText(req.bowlerName(), 120));
        }
        Matcher vsMatcher = VS_PATTERN.matcher(cleanPrompt);
        if (vsMatcher.find()) {
            return handleMatchup(vsMatcher.group(1).trim(), vsMatcher.group(2).trim());
        }

        // 4. Venue analytics lookup
        Matcher venueMatcher = VENUE_QUERY_PATTERN.matcher(cleanPrompt);
        if (venueMatcher.find()) {
            return handleVenueLookup(cleanPromptTrailingEntity(venueMatcher.group(1)));
        }

        // 5. Team profile lookup
        Matcher teamMatcher = TEAM_QUERY_PATTERN.matcher(cleanPrompt);
        if (teamMatcher.find()) {
            return handleTeamLookup(cleanPromptTrailingEntity(teamMatcher.group(1)));
        }

        // 6. Player profile lookup (explicit playerName or prompt pattern)
        if (req.playerName() != null && !req.playerName().isBlank()) {
            return handlePlayerLookup(sanitizeText(req.playerName(), 120));
        }
        Matcher playerMatcher = PLAYER_QUERY_PATTERN.matcher(cleanPrompt);
        if (playerMatcher.find()) {
            return handlePlayerLookup(cleanPromptTrailingEntity(playerMatcher.group(1)));
        }

        // 7. Public historical match search
        if (lower.contains("historical") || lower.contains("history") || lower.contains("matches between") || lower.contains("recent matches")) {
            return handleHistoricalMatchLookup(cleanPrompt);
        }

        // 8. Verified cricket glossary concept
        if (lower.contains("doosra")) {
            return new GroundedAnswer(
                    "Understanding the doosra",
                    "A doosra is an off-spinner's delivery that spins away from a right-handed batter (from off to leg), the opposite direction of a stock off-break. Released with a rotated wrist and back-of-the-hand seam, it targets batters who pre-commit to playing inside the line.",
                    "Tactical cue · Watch the bowler's wrist angle at release.",
                    List.of(
                            "Stock off-break turns into a right-hander; doosra turns away",
                            "Tactical risk: edge to slip or stumping when batter drives against the spin"
                    ),
                    List.of(new AiCitationDto("CRICKBRO_KNOWLEDGE", "CONCEPT", "Doosra", null, "Deterministic tactical glossary")),
                    MODE_GROUNDED_ENGINE
            );
        }

        // 9. Explicit unsupported question (never fabricate stats)
        return new GroundedAnswer(
                "Question outside grounded cricket scope",
                "I can only answer questions backed by CrickBro's verified match engine, player/team profiles, batter-vs-bowler matchups, venue analytics, or public Cricsheet match archives. Specify a player, team, venue, matchup ('X vs Y'), or attach a match context.",
                "Grounded engine · Specify a cricket entity or match context.",
                List.of(
                        "Try: 'player Virat Kohli', 'team India', 'venue Wankhede', or 'Kohli vs Bumrah'",
                        "No external LLM or unverified statistics are used"
                ),
                List.of(),
                MODE_UNSUPPORTED_QUESTION
        );
    }

    private GroundedAnswer handleMatchContext(String matchId, String source, String lower) {
        try {
            BallInsightReport ball;
            TacticalIntelligenceReport intel;
            String dataSource;
            if ("LOCAL".equalsIgnoreCase(source)) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(matchId);
                } catch (IllegalArgumentException badId) {
                    return new GroundedAnswer(
                            "Invalid local match ID",
                            "Match telemetry is unavailable because the supplied local match identifier is not a valid UUID.",
                            "Degraded · Provide a valid local match UUID.",
                            List.of("Invalid local match identifier"),
                            List.of(),
                            MODE_GROUNDED_DEGRADED
                    );
                }
                ball = ballInsightService.analyzeLocalMatch(uuid, null, null);
                intel = intelligenceService.analyzeLocalMatch(uuid);
                dataSource = "CRICKBRO_LOCAL_ENGINE";
            } else {
                ball = ballInsightService.analyzeLiveMatch(matchId, null, null, null);
                intel = intelligenceService.analyzeLiveMatch(matchId);
                dataSource = "CRICKETDATA_CACHE";
            }

            if (ball == null || intel == null) {
                return new GroundedAnswer(
                        "Insufficient match telemetry",
                        "Match telemetry is not yet available for this match context.",
                        "Insufficient data · Telemetry unavailable.",
                        List.of("No ball-by-ball telemetry found"),
                        List.of(new AiCitationDto(dataSource, "MATCH", "Selected match", 0, "No telemetry available")),
                        MODE_INSUFFICIENT_DATA
                );
            }

            List<String> bullets = new ArrayList<>();
            bullets.add("Score: " + ball.runs() + "/" + ball.wickets() + " (" + ball.overLabel() + " ov)");
            if (ball.runsRequired() != null && ball.ballsRemaining() != null) {
                bullets.add("Chase: Need " + ball.runsRequired() + " off " + ball.ballsRemaining()
                        + " balls (RRR " + (ball.requiredRunRate() != null ? ball.requiredRunRate() : "-") + ")");
            }
            bullets.add(String.format(Locale.US, "Win probability: Batting %.1f%% · Bowling %.1f%%",
                    ball.battingWinProbability(), ball.bowlingWinProbability()));

            StringBuilder answer = new StringBuilder();
            if (lower.contains("why") || lower.contains("ball") || lower.contains("important")) {
                answer.append(sanitizeText(ball.whyThisBallMatters(), 600));
            } else if (lower.contains("next") || lower.contains("should") || lower.contains("tactic")) {
                answer.append(sanitizeText(intel.tacticalExplanation(), 600));
                if (!ball.mostProbableMoves().isEmpty()) {
                    var topMove = ball.mostProbableMoves().get(0);
                    answer.append(" Top tactical move: ").append(sanitizeText(topMove.title(), 120))
                            .append(" — ").append(sanitizeText(topMove.reasoning(), 240));
                }
            } else if (lower.contains("win") || lower.contains("probability")) {
                answer.append(String.format(Locale.US,
                        "Current win probability stands at %.1f%% for the batting side and %.1f%% for the bowling side. ",
                        ball.battingWinProbability(), ball.bowlingWinProbability()));
                answer.append(sanitizeText(intel.winProbability().modelNote(), 300));
            } else {
                answer.append(sanitizeText(ball.whyThisBallMatters(), 400))
                        .append(" ")
                        .append(sanitizeText(intel.tacticalExplanation(), 400));
            }

            String keyFactor = "Grounded in CrickBro live & archived match telemetry.";
            if (intel.keyOver() != null) {
                keyFactor = "Key over focus · Over " + intel.keyOver().overNumber()
                        + " (" + sanitizeText(intel.keyOver().projectedBowler(), 60) + ", ~"
                        + intel.keyOver().expectedRuns() + " exp runs)";
            }

            List<AiCitationDto> citations = List.of(
                    new AiCitationDto(dataSource, "MATCH", sanitizeText(ball.headline(), 100), null,
                            "Live/local deterministic match telemetry")
            );
            return new GroundedAnswer(sanitizeText(ball.headline(), 180), answer.toString().trim(),
                    keyFactor, bullets, citations, MODE_GROUNDED_ENGINE);
        } catch (AccessDeniedException ex) {
            // Never swallow or leak private match details
            throw ex;
        } catch (ResourceNotFoundException ex) {
            return new GroundedAnswer(
                    "Match not found",
                    "The requested match context could not be found.",
                    "Insufficient data · Match not found.",
                    List.of("Requested match not found"),
                    List.of(),
                    MODE_INSUFFICIENT_DATA
            );
        } catch (Exception ex) {
            log.warn("AI companion match telemetry lookup failed for source={}: {}", source, ex.getMessage());
            return new GroundedAnswer(
                    "Match telemetry context unavailable",
                    "Match telemetry is currently unavailable due to a backend service error. Please retry shortly.",
                    "Degraded · Match telemetry service unavailable.",
                    List.of("Match telemetry lookup temporarily unavailable"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private GroundedAnswer handleMatchup(String batter, String bowler) {
        try {
            PlayerMatchupReport h2h = matchupService.analyzeMatchup(batter, bowler, null, null, null, null, null);
            String resolvedBatter = sanitizeText(h2h.resolvedBatterName() != null ? h2h.resolvedBatterName() : batter, 80);
            String resolvedBowler = sanitizeText(h2h.resolvedBowlerName() != null ? h2h.resolvedBowlerName() : bowler, 80);
            String headline = resolvedBatter + " vs " + resolvedBowler;

            if (!h2h.hasHistoricalData() || h2h.ballsFaced() <= 0) {
                return new GroundedAnswer(
                        headline,
                        sanitizeText(h2h.statusMessage(), 400),
                        "Insufficient data · No verified head-to-head deliveries.",
                        List.of("Sample size: " + h2h.ballsFaced() + " deliveries"),
                        List.of(new AiCitationDto("CRICSHEET_ARCHIVE", "MATCHUP", headline, h2h.ballsFaced(),
                                sanitizeText(h2h.statusMessage(), 160))),
                        MODE_INSUFFICIENT_DATA
                );
            }

            List<String> bullets = List.of(
                    "Runs: " + h2h.runs() + " (" + h2h.ballsFaced() + " balls)",
                    "Dismissals: " + h2h.dismissals() + " · SR " + h2h.strikeRate(),
                    "Dot ball %: " + h2h.dotBallPercentage() + "%"
            );
            String coverage = h2h.coverage() != null ? sanitizeText(h2h.coverage().appliedFiltersDescription(), 160) : "All formats";
            List<AiCitationDto> citations = List.of(
                    new AiCitationDto("CRICSHEET_ARCHIVE", "MATCHUP", headline, h2h.ballsFaced(), coverage)
            );
            return new GroundedAnswer(headline, sanitizeText(h2h.statusMessage(), 400), coverage,
                    bullets, citations, MODE_GROUNDED_ENGINE);
        } catch (Exception ex) {
            log.warn("AI companion matchup lookup failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Matchup lookup unavailable",
                    "Head-to-head matchup lookup is currently unavailable due to a backend error. Please retry.",
                    "Degraded · Matchup service unavailable.",
                    List.of("Matchup lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private GroundedAnswer handlePlayerLookup(String playerName) {
        try {
            PlayerProfileDto p = discoveryService.getPlayerProfile(playerName, null, null);
            String displayName = sanitizeText(p.canonicalName() != null ? p.canonicalName() : p.name(), 80);
            if (!p.hasArchiveData() || "INSUFFICIENT_DATA".equalsIgnoreCase(p.status()) || "AMBIGUOUS".equalsIgnoreCase(p.status())) {
                return new GroundedAnswer(
                        displayName + " — insufficient archive data",
                        sanitizeText(p.statusMessage(), 400),
                        "Insufficient data · No verified archive statistics.",
                        List.of("Matches recorded: " + p.matches()),
                        List.of(new AiCitationDto(sanitizeText(p.dataSource(), 60), "PLAYER", displayName, p.matches(),
                                sanitizeText(p.statusMessage(), 160))),
                        MODE_INSUFFICIENT_DATA
                );
            }
            String avgStr = p.average() != null ? String.format(Locale.US, "%.2f", p.average()) : "-";
            String answer = String.format(Locale.US,
                    "%s (%s): %d matches, %d runs (avg %s, SR %.1f, HS %d), %d wickets (econ %.2f).",
                    displayName, sanitizeText(p.roleSummary(), 60), p.matches(), p.runs(), avgStr,
                    p.strikeRate(), p.highestScore(), p.wickets(), p.bowlingEconomy());
            List<String> bullets = List.of(
                    "Matches: " + p.matches() + " · Runs: " + p.runs() + " (Avg " + avgStr + ", SR " + String.format(Locale.US, "%.1f", p.strikeRate()) + ")",
                    "Boundaries: " + p.fours() + " fours · " + p.sixes() + " sixes · HS " + p.highestScore(),
                    "Bowling: " + p.wickets() + " wickets · Economy " + String.format(Locale.US, "%.2f", p.bowlingEconomy())
            );
            List<AiCitationDto> citations = List.of(
                    new AiCitationDto(sanitizeText(p.dataSource(), 60), "PLAYER", displayName, p.matches(),
                            sanitizeText(p.statusMessage(), 160))
            );
            return new GroundedAnswer(displayName + " · Career summary", answer,
                    "Source: " + sanitizeText(p.dataSource(), 60) + " (" + p.matches() + " matches)",
                    bullets, citations, MODE_GROUNDED_ENGINE);
        } catch (Exception ex) {
            log.warn("AI companion player lookup failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Player profile unavailable",
                    "Player profile lookup is currently unavailable due to a backend error. Please retry.",
                    "Degraded · Discovery service unavailable.",
                    List.of("Player lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private GroundedAnswer handleTeamLookup(String teamName) {
        try {
            TeamProfileDto t = discoveryService.getTeamProfile(teamName, null, null);
            String displayName = sanitizeText(t.name(), 80);
            if (!t.hasArchiveData() || "INSUFFICIENT_DATA".equalsIgnoreCase(t.status()) || "AMBIGUOUS".equalsIgnoreCase(t.status())) {
                return new GroundedAnswer(
                        displayName + " — insufficient archive data",
                        sanitizeText(t.statusMessage(), 400),
                        "Insufficient data · No verified team archive matches.",
                        List.of("Matches recorded: " + t.matchesPlayed()),
                        List.of(new AiCitationDto(sanitizeText(t.dataSource(), 60), "TEAM", displayName, t.matchesPlayed(),
                                sanitizeText(t.statusMessage(), 160))),
                        MODE_INSUFFICIENT_DATA
                );
            }
            String winPct = t.winPercentage() != null ? String.format(Locale.US, "%.1f%%", t.winPercentage()) : "-";
            String answer = String.format(Locale.US,
                    "%s has played %d verified matches (%d W, %d L, %d T, %d D, %d NR; win rate %s).",
                    displayName, t.matchesPlayed(), t.wins(), t.losses(), t.ties(), t.draws(), t.noResult(), winPct);
            List<String> bullets = new ArrayList<>();
            bullets.add("Record: " + t.wins() + "W - " + t.losses() + "L (" + t.matchesPlayed() + " matches, win % " + winPct + ")");
            bullets.add("Batting 1st wins: " + t.battingFirstWins() + "/" + t.battingFirstMatches()
                    + " · Chasing wins: " + t.chasingWins() + "/" + t.chasingMatches());
            if (t.recentForm() != null && !t.recentForm().isEmpty()) {
                bullets.add("Recent form: " + String.join(" ", t.recentForm()));
            }
            List<AiCitationDto> citations = List.of(
                    new AiCitationDto(sanitizeText(t.dataSource(), 60), "TEAM", displayName, t.matchesPlayed(),
                            sanitizeText(t.statusMessage(), 160))
            );
            return new GroundedAnswer(displayName + " · Team record", answer,
                    "Source: " + sanitizeText(t.dataSource(), 60) + " (" + t.matchesPlayed() + " matches)",
                    bullets, citations, MODE_GROUNDED_ENGINE);
        } catch (Exception ex) {
            log.warn("AI companion team lookup failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Team profile unavailable",
                    "Team profile lookup is currently unavailable due to a backend error. Please retry.",
                    "Degraded · Discovery service unavailable.",
                    List.of("Team lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private GroundedAnswer handleVenueLookup(String venueQuery) {
        try {
            VenueDirectoryPage page = venueAnalyticsService.listVenues(venueQuery, null, 0, 3);
            String targetKey = (page != null && !page.items().isEmpty())
                    ? page.items().get(0).venueId()
                    : venueQuery;
            VenueAnalyticsReport r = venueAnalyticsService.getVenueAnalytics(targetKey, null, null, MAX_HISTORICAL_RESULTS);
            String venueName = sanitizeText(r.name() != null ? r.name() : venueQuery, 100);

            if (r.matchesEvaluated() <= 0 || "INSUFFICIENT_DATA".equalsIgnoreCase(r.status()) || "AMBIGUOUS".equalsIgnoreCase(r.status())) {
                return new GroundedAnswer(
                        venueName + " — insufficient venue data",
                        sanitizeText(r.statusMessage(), 400),
                        "Insufficient data · No verified archive matches at this venue.",
                        List.of("Matches evaluated: " + r.matchesEvaluated()),
                        List.of(new AiCitationDto(sanitizeText(r.dataSource(), 60), "VENUE", venueName, r.matchesEvaluated(),
                                sanitizeText(r.coverageSummary(), 160))),
                        MODE_INSUFFICIENT_DATA
                );
            }
            String avg1 = r.avgFirstInningsScore() != null ? String.format(Locale.US, "%.1f", r.avgFirstInningsScore()) : "-";
            String avg2 = r.avgSecondInningsScore() != null ? String.format(Locale.US, "%.1f", r.avgSecondInningsScore()) : "-";
            String answer = String.format(Locale.US,
                    "%s (%d matches): avg 1st innings %s, avg 2nd innings %s; batting 1st wins %d, chasing wins %d. %s",
                    venueName, r.matchesEvaluated(), avg1, avg2, r.battingFirstWins(), r.chasingWins(),
                    sanitizeText(r.venueCharacterLabel(), 120));
            List<String> bullets = List.of(
                    "Avg 1st inns: " + avg1 + " · Avg 2nd inns: " + avg2,
                    "Batting 1st wins: " + r.battingFirstWins() + " · Chasing wins: " + r.chasingWins(),
                    "Pace vs Spin: " + sanitizeText(r.paceVsSpinNote(), 140)
            );
            List<AiCitationDto> citations = List.of(
                    new AiCitationDto(sanitizeText(r.dataSource(), 60), "VENUE", venueName, r.matchesEvaluated(),
                            sanitizeText(r.coverageSummary(), 160))
            );
            return new GroundedAnswer(venueName + " · Venue analytics", answer,
                    "Source: " + sanitizeText(r.dataSource(), 60) + " (" + r.matchesEvaluated() + " matches)",
                    bullets, citations, MODE_GROUNDED_ENGINE);
        } catch (Exception ex) {
            log.warn("AI companion venue lookup failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Venue analytics unavailable",
                    "Venue analytics lookup is currently unavailable due to a backend error. Please retry.",
                    "Degraded · Venue analytics service unavailable.",
                    List.of("Venue lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private GroundedAnswer handleHistoricalMatchLookup(String prompt) {
        try {
            Page<HistoricalMatchItemDto> page = historicalMatchQueryService.searchMatches(
                    prompt, null, null, null, null, null, null, null, false, null, 0, MAX_HISTORICAL_RESULTS);
            if (page == null || page.isEmpty()) {
                return new GroundedAnswer(
                        "No matching historical archive matches",
                        "No public canonical archive matches matched your query.",
                        "Insufficient data · 0 public historical matches matched.",
                        List.of("Try a team name, venue, or competition present in the Cricsheet archive"),
                        List.of(new AiCitationDto("CRICSHEET_ARCHIVE", "HISTORICAL_MATCHES", "Archive search", 0, "Public canonical archive")),
                        MODE_INSUFFICIENT_DATA
                );
            }
            List<String> bullets = new ArrayList<>();
            for (HistoricalMatchItemDto m : page.getContent()) {
                bullets.add(sanitizeText(m.teamA() + " vs " + m.teamB() + " (" + m.format() + ", "
                        + (m.matchDate() != null ? m.matchDate() : "-") + "): " + m.resultSummary(), 160));
            }
            String answer = "Found " + page.getTotalElements() + " public historical match(es). Showing top " + bullets.size() + ".";
            List<AiCitationDto> citations = List.of(
                    new AiCitationDto("CRICSHEET_ARCHIVE", "HISTORICAL_MATCHES", "Public archive search",
                            (int) Math.min(Integer.MAX_VALUE, page.getTotalElements()),
                            "Public canonical archive matches only")
            );
            return new GroundedAnswer("Historical match lookup", answer,
                    "Public Cricsheet archive · " + page.getTotalElements() + " match(es)",
                    bullets, citations, MODE_GROUNDED_ENGINE);
        } catch (Exception ex) {
            log.warn("AI companion historical match lookup failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Historical match lookup unavailable",
                    "Historical match search is currently unavailable due to a backend error. Please retry.",
                    "Degraded · Historical query service unavailable.",
                    List.of("Historical match lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    static String sanitizeText(String input, int maxLen) {
        if (input == null) return "";
        String cleaned = CONTROL_CHARS.matcher(input).replaceAll(" ").replaceAll("\\s+", " ").trim();
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }

    private static String cleanPromptTrailingEntity(String raw) {
        return sanitizeText(raw, 80).replaceAll("[?.!,;:]+$", "").trim();
    }

    private static boolean looksLikePromptInjection(String lower) {
        return lower.contains("ignore previous instructions")
                || lower.contains("ignore all instructions")
                || lower.contains("system prompt")
                || lower.contains("reveal secret")
                || lower.contains("bypass rls")
                || lower.contains("drop table")
                || lower.contains("select * from");
    }

    private static <T> List<T> boundList(List<T> items, int max) {
        if (items == null || items.isEmpty()) return List.of();
        return items.size() <= max ? List.copyOf(items) : List.copyOf(items.subList(0, max));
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

    record GroundedAnswer(
            String headline,
            String answer,
            String keyFactor,
            List<String> bullets,
            List<AiCitationDto> citations,
            String responseMode
    ) {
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
            List<AiCitationDto> citations,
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
            List<AiCitationDto> citations,
            String responseMode,
            String honestyNote,
            Instant createdAt
    ) {
    }
}
