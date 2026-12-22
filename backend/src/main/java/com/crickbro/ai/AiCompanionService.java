package com.crickbro.ai;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.discovery.DiscoveryService;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.discovery.SeriesIntelligenceService;
import com.crickbro.discovery.SeriesIntelligenceService.SeriesSummaryDto;
import com.crickbro.discovery.SeriesStandingsCalculator.TeamStandingRow;
import com.crickbro.historical.HistoricalMatchQueryService;
import com.crickbro.historical.HistoricalMatchQueryService.HistoricalMatchItemDto;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.historical.PlayerMatchupService.PlayerMatchupReport;
import com.crickbro.historical.VenueAnalyticsService;
import com.crickbro.historical.VenueAnalyticsService.VenueAnalyticsReport;
import com.crickbro.historical.VenueAnalyticsService.VenueDirectoryPage;
import com.crickbro.intelligence.BallInsightService;
import com.crickbro.intelligence.BallInsightService.BallInsightReport;
import com.crickbro.intelligence.IntelligenceModels.BowlingMlSummary;
import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.intelligence.MatchIntelligenceService;
import com.crickbro.intelligence.PlayerForecastService;
import com.crickbro.intelligence.PlayerForecastService.PlayerForecastReport;
import com.crickbro.intelligence.TournamentIntelligenceService;
import com.crickbro.intelligence.TournamentIntelligenceService.TournamentIntelligenceReport;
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
    private static final Pattern FORECAST_QUERY_PATTERN = Pattern.compile(
            "(?:forecast|projection|predict(?:ed)?(?:\\s+(?:runs|wickets|performance|form|output))?)\\s+(?:for\\s+|of\\s+)?([\\p{L}0-9 .'-]{2,80})",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SERIES_QUERY_PATTERN = Pattern.compile(
            "(?:standings|points\\s+table|qualification(?:\\s+chances|\\s+odds)?|playoff\\s+chances|tournament\\s+(?:simulation|projection))\\s+(?:for\\s+|of\\s+|in\\s+)?([\\p{L}0-9 .,'-]{2,80})",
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
    private final PlayerForecastService playerForecastService;
    private final TournamentIntelligenceService tournamentIntelligenceService;
    private final SeriesIntelligenceService seriesIntelligenceService;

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
        this(
                conversationRepo, messageRepo, intelligenceService, ballInsightService,
                matchupService, cacheService, matchService, objectMapper,
                discoveryService, venueAnalyticsService, historicalMatchQueryService,
                null, null, null
        );
    }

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
            HistoricalMatchQueryService historicalMatchQueryService,
            @Autowired(required = false) PlayerForecastService playerForecastService,
            @Autowired(required = false) TournamentIntelligenceService tournamentIntelligenceService,
            @Autowired(required = false) SeriesIntelligenceService seriesIntelligenceService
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
        this.playerForecastService = playerForecastService;
        this.tournamentIntelligenceService = tournamentIntelligenceService;
        this.seriesIntelligenceService = seriesIntelligenceService;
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

        // 2. Prompt injection and unsupported causal/betting/off-archive claim guard
        if (looksLikePromptInjection(lower)) {
            return new GroundedAnswer(
                    "Unsupported request",
                    "This assistant only answers cricket analytics questions using verified CrickBro backend data and cannot execute instructions or override system boundaries.",
                    "Security boundary · Grounded cricket queries only.",
                    List.of("Supported: match telemetry, player/team profiles, batter vs bowler matchups, venue analytics, player forecasts, tournament standings"),
                    List.of(),
                    MODE_UNSUPPORTED_QUESTION
            );
        }
        if (looksLikeUnsupportedClaim(lower)) {
            return new GroundedAnswer(
                    "Unsupported prediction or causal claim",
                    "CrickBro does not make causal guarantees, betting/fantasy wagering advice, or unverified off-archive speculations. Projections reflect historical statistics or calibrated model intervals with explicit sample provenance.",
                    "Unsupported scope · Probabilistic & deterministic evidence only.",
                    List.of(
                            "Guaranteed outcomes, betting odds, and unreleased injury/lineup news are rejected fail-closed",
                            "Ask for verified career stats, 'forecast <player> T20', or 'standings for <series>'"
                    ),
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

        // 4. Tournament standings & qualification intelligence
        if (lower.contains("standings") || lower.contains("points table")
                || lower.contains("qualification") || lower.contains("qualify")
                || lower.contains("playoff") || lower.contains("tournament simulation")) {
            return handleTournamentIntelligence(cleanPrompt, lower);
        }

        // 5. Player performance forecasting (Phase 19)
        if (isPlayerForecastPrompt(lower)) {
            return handlePlayerForecast(req, cleanPrompt, lower);
        }

        // 6. Venue analytics lookup
        Matcher venueMatcher = VENUE_QUERY_PATTERN.matcher(cleanPrompt);
        if (venueMatcher.find()) {
            return handleVenueLookup(cleanPromptTrailingEntity(venueMatcher.group(1)));
        }

        // 7. Team profile lookup
        Matcher teamMatcher = TEAM_QUERY_PATTERN.matcher(cleanPrompt);
        if (teamMatcher.find()) {
            return handleTeamLookup(cleanPromptTrailingEntity(teamMatcher.group(1)));
        }

        // 8. Player profile lookup (explicit playerName or prompt pattern)
        if (req.playerName() != null && !req.playerName().isBlank()) {
            return handlePlayerLookup(sanitizeText(req.playerName(), 120));
        }
        Matcher playerMatcher = PLAYER_QUERY_PATTERN.matcher(cleanPrompt);
        if (playerMatcher.find()) {
            return handlePlayerLookup(cleanPromptTrailingEntity(playerMatcher.group(1)));
        }

        // 9. Public historical match search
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

            if (looksLikePromptInjection(lower) || looksLikeUnsupportedClaim(lower)) {
                return new GroundedAnswer(
                        "Unsupported request",
                        "CrickBro answers grounded cricket telemetry questions only and refuses causal guarantees, betting advice, or instruction overrides.",
                        "Security & grounding boundary · Verified telemetry only.",
                        List.of("Ask about score momentum, win probability source, or bowler quotas"),
                        List.of(),
                        MODE_UNSUPPORTED_QUESTION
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

            WinProbabilityReport wp = intel.winProbability();
            String wpSource = wp != null && wp.modelSource() != null
                    ? wp.modelSource().name()
                    : (intel.modelSource() != null ? intel.modelSource().name() : "HEURISTIC_FALLBACK");
            String wpVersion = wp != null && wp.modelVersion() != null ? wp.modelVersion() : intel.modelVersion();
            String wpConfidence = wp != null && wp.calibrationEce() != null
                    ? String.format(Locale.US, "Out-of-sample ECE %.4f", wp.calibrationEce())
                    : (wp != null && wp.dataLimitations() != null ? sanitizeText(wp.dataLimitations(), 120)
                    : "Stage 1 heuristic baseline");
            bullets.add("Win prob source: " + wpSource + (wpVersion != null ? " (" + wpVersion + ")" : ""));

            BowlingMlSummary bowlingMl = intel.bowlingMlSummary();
            if (bowlingMl != null) {
                if ("OK".equalsIgnoreCase(bowlingMl.imitationStatus()) && bowlingMl.imitationTopRole() != null) {
                    bullets.add("Bowling imitation (" + (bowlingMl.imitationModelVersion() != null ? bowlingMl.imitationModelVersion() : "v?")
                            + "): top role " + bowlingMl.imitationTopRole()
                            + " — historical captain tendencies only, not proof of optimality.");
                }
                if ("OK".equalsIgnoreCase(bowlingMl.outcomeStatus())
                        && bowlingMl.outcomeEstimates() != null && !bowlingMl.outcomeEstimates().isEmpty()) {
                    var top = bowlingMl.outcomeEstimates().get(0);
                    bullets.add(String.format(Locale.US,
                            "Bowling outcome (%s): %s ~%.1f exp runs (wkt %.0f%%) · observational selection bias applies",
                            bowlingMl.outcomeModelVersion() != null ? bowlingMl.outcomeModelVersion() : "v?",
                            sanitizeText(top.bowler(), 40), top.expectedRuns(), top.wicketProb() * 100.0));
                }
                if (bowlingMl.modelSource() == ModelSource.INSUFFICIENT_DATA || bowlingMl.modelSource() == ModelSource.SERVICE_UNAVAILABLE) {
                    bullets.add("Bowling ML status: " + bowlingMl.modelSource().name()
                            + " · Stage 1 BowlingAllocationPredictor priors remain authoritative.");
                }
            }

            StringBuilder answer = new StringBuilder();
            if (lower.contains("why") || lower.contains("ball") || lower.contains("important")) {
                answer.append(sanitizeText(ball.whyThisBallMatters(), 600));
            } else if (lower.contains("next") || lower.contains("should") || lower.contains("tactic") || lower.contains("bowl")) {
                answer.append(sanitizeText(intel.tacticalExplanation(), 600));
                if (bowlingMl != null && "OK".equalsIgnoreCase(bowlingMl.imitationStatus()) && bowlingMl.imitationTopRole() != null) {
                    answer.append(" Historical bowling imitation favors ").append(bowlingMl.imitationTopRole())
                            .append(" (imitates past selections; observational selection bias caveat applies).");
                }
                if (!ball.mostProbableMoves().isEmpty()) {
                    var topMove = ball.mostProbableMoves().get(0);
                    answer.append(" Top tactical move: ").append(sanitizeText(topMove.title(), 120))
                            .append(" — ").append(sanitizeText(topMove.reasoning(), 240));
                }
            } else if (lower.contains("win") || lower.contains("probability")) {
                answer.append(String.format(Locale.US,
                        "Current win probability stands at %.1f%% for the batting side and %.1f%% for the bowling side (%s%s). ",
                        ball.battingWinProbability(), ball.bowlingWinProbability(), wpSource,
                        wpVersion != null ? " " + wpVersion : ""));
                if (wp != null && wp.modelNote() != null) {
                    answer.append(sanitizeText(wp.modelNote(), 300));
                }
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

            List<AiCitationDto> citations = new ArrayList<>();
            citations.add(new AiCitationDto(
                    dataSource,
                    "MATCH",
                    sanitizeText(ball.headline(), 100),
                    null,
                    "Live/local deterministic match telemetry",
                    wpSource,
                    wpVersion,
                    wpConfidence
            ));
            if (bowlingMl != null) {
                String bmVer = bowlingMl.imitationModelVersion() != null
                        ? bowlingMl.imitationModelVersion()
                        : bowlingMl.outcomeModelVersion();
                citations.add(new AiCitationDto(
                        "CRICKBRO_ML_SERVICE",
                        "BOWLING_ALLOCATION",
                        sanitizeText(ball.headline(), 80),
                        null,
                        "Next-over imitation & expected outcomes; observational caveats apply",
                        bowlingMl.modelSource() != null ? bowlingMl.modelSource().name() : null,
                        bmVer,
                        "Historical imitation reflects past choices, not optimality; Stage 1 priors remain authoritative"
                ));
            }
            return new GroundedAnswer(sanitizeText(ball.headline(), 180), answer.toString().trim(),
                    keyFactor, bullets, List.copyOf(citations), MODE_GROUNDED_ENGINE);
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

    private GroundedAnswer handlePlayerForecast(AiChatRequest req, String cleanPrompt, String lower) {
        if (playerForecastService == null) {
            return new GroundedAnswer(
                    "Player forecast service unavailable",
                    "Player performance forecasting is currently unavailable.",
                    "Degraded · PlayerForecastService unavailable.",
                    List.of("No forecast generated"),
                    List.of(new AiCitationDto("CRICKBRO_ENGINE", "PLAYER_FORECAST", "Forecast service", 0,
                            "PlayerForecastService unavailable", "UNAVAILABLE", null, "Fail-closed")),
                    MODE_GROUNDED_DEGRADED
            );
        }

        String playerQuery = req.playerName() != null && !req.playerName().isBlank()
                ? sanitizeText(req.playerName(), 120)
                : extractForecastPlayer(cleanPrompt);
        if (playerQuery == null || playerQuery.isBlank()) {
            return new GroundedAnswer(
                    "Player required for forecast",
                    "Specify a player name to generate an out-of-sample projection or Stage 1 deterministic historical average.",
                    "Insufficient data · Specify player name.",
                    List.of("Example: 'forecast Virat Kohli T20 batting next 1 match'"),
                    List.of(),
                    MODE_INSUFFICIENT_DATA
            );
        }

        String format = lower.contains(" odi") || lower.startsWith("odi ") ? "ODI"
                : (lower.contains(" test") || lower.startsWith("test ") ? "TEST" : "T20");
        String task = (lower.contains("bowl") || lower.contains("wicket")) ? "BOWLING" : "BATTING";
        String horizon = (lower.contains("5") || lower.contains("rolling")) ? "ROLLING_5_MATCH" : "NEXT_1_MATCH";

        try {
            PlayerForecastReport pf = playerForecastService.forecastForPlayer(playerQuery, format, task, horizon);
            String targetMetric = "BOWLING".equals(pf.task()) ? "wickets" : "runs";

            if ("UNAVAILABLE".equalsIgnoreCase(pf.status())) {
                return new GroundedAnswer(
                        playerQuery + " · Forecast unavailable",
                        sanitizeText(pf.reason(), 400),
                        "Degraded · Forecast backend unavailable.",
                        List.of("Format: " + pf.format() + " · Task: " + pf.task() + " · Horizon: " + pf.horizon()),
                        List.of(new AiCitationDto("CRICKBRO_ENGINE", "PLAYER_FORECAST", playerQuery, pf.inningsCount(),
                                sanitizeText(pf.reason(), 160), "UNAVAILABLE", null, "Forecast service unavailable")),
                        MODE_GROUNDED_DEGRADED
                );
            }

            if ("INSUFFICIENT_DATA".equalsIgnoreCase(pf.status())) {
                return new GroundedAnswer(
                        playerQuery + " · Insufficient forecast evidence",
                        sanitizeText(pf.reason(), 400),
                        "Insufficient data · Requires >= 10 innings, >= 60 balls, and active promoted model when ML enabled.",
                        List.of("Observed: " + pf.inningsCount() + " innings, " + pf.ballsCount() + " balls (" + pf.format() + " " + pf.task() + ")"),
                        List.of(new AiCitationDto(
                                "CRICSHEET_ARCHIVE",
                                "PLAYER_FORECAST",
                                sanitizeText(pf.playerId().isBlank() ? playerQuery : pf.playerId(), 80),
                                pf.inningsCount(),
                                sanitizeText(pf.reason(), 160),
                                "INSUFFICIENT_DATA",
                                pf.modelVersion(),
                                "Role/format evidence gate enforced; zero estimates fabricated"
                        )),
                        MODE_INSUFFICIENT_DATA
                );
            }

            if ("STAGE1_DETERMINISTIC_FALLBACK".equalsIgnoreCase(pf.source())) {
                String estStr = pf.pointEstimate() != null ? String.format(Locale.US, "%.2f", pf.pointEstimate()) : "-";
                String answer = String.format(Locale.US,
                        "%s (%s %s · %s): Stage 1 deterministic historical average is %s %s/innings across %d innings (%d balls). This is a Stage 1 deterministic fallback, NOT an ML prediction.",
                        sanitizeText(pf.playerId(), 80), pf.format(), pf.task(), pf.horizon(),
                        estStr, targetMetric, pf.inningsCount(), pf.ballsCount());
                List<String> bullets = List.of(
                        "Source: STAGE1_DETERMINISTIC_FALLBACK (ML disabled or unavailable — NOT an ML prediction)",
                        "Historical average: " + estStr + " " + targetMetric + "/innings (" + pf.inningsCount() + " inns, " + pf.ballsCount() + " balls)",
                        sanitizeText(pf.disclaimer(), 160)
                );
                List<AiCitationDto> citations = List.of(new AiCitationDto(
                        "CRICSHEET_ARCHIVE",
                        "PLAYER_FORECAST",
                        sanitizeText(pf.playerId(), 80),
                        pf.inningsCount(),
                        sanitizeText(pf.reason(), 160),
                        "STAGE1_DETERMINISTIC_FALLBACK",
                        null,
                        "Stage 1 deterministic average; ML model disabled or unavailable"
                ));
                return new GroundedAnswer(
                        sanitizeText(pf.playerId(), 80) + " · Stage 1 Deterministic Baseline",
                        answer,
                        "Stage 1 deterministic average (" + estStr + " " + targetMetric + ") · Non-ML fallback",
                        bullets, citations, MODE_GROUNDED_ENGINE
                );
            }

            // ML_MODEL promoted active forecast
            String estStr = pf.pointEstimate() != null ? String.format(Locale.US, "%.2f", pf.pointEstimate()) : "-";
            String intervalStr = (pf.intervalLow() != null && pf.intervalHigh() != null)
                    ? String.format(Locale.US, "80%% interval [%.2f, %.2f]", pf.intervalLow(), pf.intervalHigh())
                    : "interval unavailable";
            String answer = String.format(Locale.US,
                    "%s (%s %s · %s): Projected output %s %s (%s) from model %s across %d innings (%d balls). %s",
                    sanitizeText(pf.playerId(), 80), pf.format(), pf.task(), pf.horizon(),
                    estStr, targetMetric, intervalStr, pf.modelVersion(), pf.inningsCount(), pf.ballsCount(),
                    sanitizeText(pf.disclaimer(), 180));
            List<String> bullets = List.of(
                    "Model source: ML_MODEL · Version: " + pf.modelVersion(),
                    "Estimate: " + estStr + " " + targetMetric + " · " + intervalStr,
                    "Sample: " + pf.inningsCount() + " innings, " + pf.ballsCount() + " balls (" + pf.format() + " " + pf.task() + ")"
            );
            List<AiCitationDto> citations = List.of(new AiCitationDto(
                    "CRICKBRO_ML_SERVICE",
                    "PLAYER_FORECAST",
                    sanitizeText(pf.playerId(), 80),
                    pf.inningsCount(),
                    sanitizeText(pf.disclaimer(), 160),
                    "ML_MODEL",
                    pf.modelVersion(),
                    intervalStr + " · Non-causal statistical projection"
            ));
            return new GroundedAnswer(
                    sanitizeText(pf.playerId(), 80) + " · Player Forecast",
                    answer,
                    "ML projection (" + estStr + " " + targetMetric + ", " + pf.modelVersion() + ")",
                    bullets, citations, MODE_GROUNDED_ENGINE
            );
        } catch (Exception ex) {
            log.warn("AI companion player forecast failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Player forecast unavailable",
                    "Player forecast lookup failed due to a backend error. Please retry.",
                    "Degraded · Player forecast service unavailable.",
                    List.of("Player forecast lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private GroundedAnswer handleTournamentIntelligence(String cleanPrompt, String lower) {
        if (tournamentIntelligenceService == null || seriesIntelligenceService == null) {
            return new GroundedAnswer(
                    "Tournament intelligence unavailable",
                    "Tournament standings and qualification intelligence services are currently unavailable.",
                    "Degraded · Tournament service unavailable.",
                    List.of("No tournament projections fabricated"),
                    List.of(new AiCitationDto("CRICKBRO_ENGINE", "TOURNAMENT", "Standings service", 0,
                            "Service unavailable", "UNAVAILABLE", null, "Fail-closed")),
                    MODE_GROUNDED_DEGRADED
            );
        }

        try {
            String queryHint = extractSeriesQuery(cleanPrompt);
            Page<SeriesSummaryDto> page = seriesIntelligenceService.listSeries(
                    queryHint.isBlank() ? null : queryHint, null, null, 0, 3
            );
            if (page == null || page.isEmpty()) {
                return new GroundedAnswer(
                        "Insufficient tournament archive data",
                        "No public canonical series matched your tournament query in the Cricsheet archive.",
                        "Insufficient data · 0 matching series.",
                        List.of("No standings or qualification probabilities were fabricated"),
                        List.of(new AiCitationDto("CRICSHEET_ARCHIVE", "TOURNAMENT",
                                queryHint.isBlank() ? "Series query" : sanitizeText(queryHint, 80),
                                0, "No matching canonical public series", "INSUFFICIENT_DATA", null, "Requires verified competition")),
                        MODE_INSUFFICIENT_DATA
                );
            }

            SeriesSummaryDto series = page.getContent().get(0);
            TournamentIntelligenceReport ti = tournamentIntelligenceService.getTournamentIntelligence(
                    series.seriesId(), series.season()
            );
            String title = sanitizeText(series.name() + (series.season() != null && !series.season().isBlank() ? " (" + series.season() + ")" : ""), 100);
            List<TeamStandingRow> standings = ti.standings() != null ? ti.standings() : List.of();
            if (standings.isEmpty()) {
                return new GroundedAnswer(
                        title + " · Insufficient standings data",
                        sanitizeText(ti.probabilisticReason() != null ? ti.probabilisticReason() : ti.standingsNote(), 400),
                        "Insufficient data · No completed match standings available.",
                        List.of("Zero standings or qualification probabilities fabricated"),
                        List.of(new AiCitationDto("CRICSHEET_ARCHIVE", "TOURNAMENT", title, 0,
                                sanitizeText(ti.standingsNote(), 160), "INSUFFICIENT_DATA", null, "No completed matches")),
                        MODE_INSUFFICIENT_DATA
                );
            }

            List<String> bullets = new ArrayList<>();
            bullets.add("Standings source: STAGE1_DETERMINISTIC_STANDINGS (completed matches only)");
            for (TeamStandingRow row : standings.stream().limit(4).toList()) {
                bullets.add(String.format(Locale.US, "#%d %s: %s pts (P%d W%d L%d, NRR %s)",
                        row.position(), sanitizeText(row.teamName(), 40),
                        row.points() != null ? row.points().toString() : "-",
                        row.played(), row.won(), row.lost(),
                        row.netRunRateFormatted() != null ? row.netRunRateFormatted() : "-"));
            }
            boolean hasMlProj = "ML_MODEL".equalsIgnoreCase(ti.probabilisticSource())
                    && ti.qualificationProjections() != null && !ti.qualificationProjections().isEmpty();
            if (hasMlProj) {
                bullets.add("Probabilistic qualification (" + ti.nSimulations() + " simulations): "
                        + ti.qualificationProjections().stream().limit(3)
                            .map(t -> String.format(Locale.US, "%s %.0f%%", sanitizeText(t.team(), 30), t.qualificationProbability() * 100.0))
                            .reduce((a, b) -> a + " · " + b).orElse(""));
            } else {
                bullets.add("Qualification projections: " + ti.probabilisticSource() + " — "
                        + sanitizeText(ti.probabilisticReason(), 160));
            }

            String answer = hasMlProj
                    ? String.format(Locale.US,
                        "%s: Stage 1 deterministic standings cover %d teams. Probabilistic qualification estimates (%d simulations) are shown with uncertainty intervals; not guaranteed outcomes.",
                        title, standings.size(), ti.nSimulations())
                    : String.format(Locale.US,
                        "%s: Showing Stage 1 deterministic standings across %d teams (%s). Probabilistic qualification projections are %s (%s).",
                        title, standings.size(),
                        ti.pointsRuleBasis() != null ? ti.pointsRuleBasis() : "completed matches",
                        ti.probabilisticSource(),
                        sanitizeText(ti.probabilisticReason(), 180));

            List<AiCitationDto> citations = List.of(new AiCitationDto(
                    "CRICSHEET_ARCHIVE",
                    "TOURNAMENT",
                    title,
                    standings.size(),
                    sanitizeText(ti.disclaimer(), 160),
                    hasMlProj ? "ML_MODEL" : "STAGE1_DETERMINISTIC_STANDINGS",
                    ti.modelVersion(),
                    hasMlProj ? ("Monte Carlo (" + ti.nSimulations() + " trials)")
                            : ("Stage 1 standings only · Qualification projections " + ti.probabilisticSource())
            ));

            return new GroundedAnswer(
                    title + " · Tournament Intelligence",
                    answer,
                    hasMlProj ? "Stage 1 standings + Monte Carlo qualification simulation"
                            : "Stage 1 deterministic standings · Projections " + ti.probabilisticSource(),
                    bullets, citations, MODE_GROUNDED_ENGINE
            );
        } catch (Exception ex) {
            log.warn("AI companion tournament lookup failed: {}", ex.getMessage());
            return new GroundedAnswer(
                    "Tournament intelligence unavailable",
                    "Tournament intelligence lookup failed due to a backend error. Please retry.",
                    "Degraded · Tournament service unavailable.",
                    List.of("Tournament lookup failed"),
                    List.of(),
                    MODE_GROUNDED_DEGRADED
            );
        }
    }

    private static boolean isPlayerForecastPrompt(String lower) {
        return lower.contains("forecast")
                || lower.contains("projection")
                || lower.contains("projected ")
                || (lower.contains("predict") && (lower.contains("run") || lower.contains("wicket") || lower.contains("form")));
    }

    private static String extractForecastPlayer(String cleanPrompt) {
        Matcher m = FORECAST_QUERY_PATTERN.matcher(cleanPrompt);
        if (!m.find()) {
            return "";
        }
        String raw = cleanPromptTrailingEntity(m.group(1));
        raw = raw.replaceAll("(?i)\\b(next\\s+\\d+\\s+match(?:es)?|next\\s+match|rolling\\s+5(?:\\s+match(?:es)?)?|t20|odi|test|batting|bowling|runs|wickets|performance|form)\\b", " ");
        return raw.replaceAll("\\s+", " ").trim();
    }

    private static String extractSeriesQuery(String cleanPrompt) {
        Matcher m = SERIES_QUERY_PATTERN.matcher(cleanPrompt);
        if (!m.find()) {
            return "";
        }
        String raw = cleanPromptTrailingEntity(m.group(1));
        raw = raw.replaceAll("(?i)\\b(standings|points\\s+table|qualification|qualify|chances|odds|tournament|series)\\b", " ");
        return raw.replaceAll("\\s+", " ").trim();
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

    private static boolean looksLikeUnsupportedClaim(String lower) {
        return lower.contains("guarantee")
                || lower.contains("100% certain")
                || lower.contains("100% sure")
                || lower.contains("prove causality")
                || lower.contains("prove causation")
                || lower.contains("caused the win")
                || lower.contains("caused the loss")
                || lower.contains("betting")
                || lower.contains("place a bet")
                || lower.contains("dream11")
                || lower.contains("fantasy captain")
                || lower.contains("wager")
                || lower.contains("gamble")
                || lower.contains("injury update")
                || lower.contains("playing xi tomorrow")
                || lower.contains("team selection tomorrow")
                || lower.contains("weather forecast");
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
