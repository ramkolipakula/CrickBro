package com.crickbro.cricketdata;

import com.crickbro.cricketdata.NormalizedMatchModels.FreshnessStatus;
import com.crickbro.cricketdata.NormalizedMatchModels.InningsSummary;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBallEntry;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBatterLine;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBowlerLine;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedFallOfWicket;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedScorecardInnings;
import com.crickbro.cricketdata.NormalizedMatchModels.TeamBadge;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * CricketData.org (CricAPI v1) implementation of CricketDataProvider.
 * All API key handling stays strictly server-side.
 */
@Component
public class CricketDataOrgProvider implements CricketDataProvider {

    private static final Logger log = LoggerFactory.getLogger(CricketDataOrgProvider.class);
    private static final Pattern API_KEY_QUERY_PATTERN =
            Pattern.compile("(?i)([?&]apikey=)[^&\\s\"'<>]+");

    private final CricketApiProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final CricketDataQuotaTracker quotaTracker;

    @Autowired
    public CricketDataOrgProvider(
            CricketApiProperties properties,
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            @Autowired(required = false) CricketDataQuotaTracker quotaTracker
    ) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.quotaTracker = quotaTracker != null ? quotaTracker : new CricketDataQuotaTracker();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, properties.connectTimeoutMs())))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(Math.max(1000, properties.readTimeoutMs())));

        String baseUrl = properties.baseUrl() != null && !properties.baseUrl().isBlank()
                ? properties.baseUrl().replaceAll("/+$", "")
                : "https://api.cricapi.com/v1";

        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * Constructor allowing custom pre-configured RestClient (used in MockRestServiceServer tests).
     */
    CricketDataOrgProvider(CricketApiProperties properties, RestClient restClient, ObjectMapper objectMapper) {
        this(properties, restClient, objectMapper, new CricketDataQuotaTracker());
    }

    CricketDataOrgProvider(
            CricketApiProperties properties,
            RestClient restClient,
            ObjectMapper objectMapper,
            CricketDataQuotaTracker quotaTracker
    ) {
        this.properties = properties;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.quotaTracker = quotaTracker != null ? quotaTracker : new CricketDataQuotaTracker();
    }

    @Override
    public String providerName() {
        return properties.provider() != null && !properties.provider().isBlank()
                ? properties.provider()
                : "cricketdata";
    }

    @Override
    public boolean isConfigured() {
        return properties.hasValidApiKey();
    }

    @Override
    public ProviderResponse<List<NormalizedMatchSummary>> getLiveMatches() {
        JsonNode root = executeGet("/currentMatches", Map.of("offset", "0"), true);
        List<NormalizedMatchSummary> all = parseMatchList(root.path("data"));
        List<NormalizedMatchSummary> live = all.stream()
                .filter(m -> m.category() == DiscoveryCategory.LIVE)
                .toList();
        return extractResponse(root, live, null);
    }

    @Override
    public ProviderResponse<List<NormalizedMatchSummary>> getUpcomingMatches() {
        JsonNode root = executeGet("/matches", Map.of("offset", "0"), true);
        List<NormalizedMatchSummary> upcoming = parseMatchList(root.path("data")).stream()
                .filter(m -> m.category() == DiscoveryCategory.UPCOMING)
                .sorted(Comparator.comparing(
                        NormalizedMatchSummary::startTimeUtc,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return extractResponse(root, upcoming, null);
    }

    @Override
    public ProviderResponse<List<NormalizedMatchSummary>> getRecentMatches() {
        JsonNode root = executeGet("/currentMatches", Map.of("offset", "0"), true);
        List<NormalizedMatchSummary> completed = parseMatchList(root.path("data")).stream()
                .filter(m -> m.category() == DiscoveryCategory.COMPLETED)
                .toList();
        return extractResponse(root, completed, null);
    }

    @Override
    public ProviderResponse<NormalizedMatchSummary> getMatchDetails(String matchId) {
        JsonNode root = executeGet("/match_info", Map.of("id", matchId), true);
        JsonNode data = root.path("data");
        if (data.isMissingNode() || !data.isObject()) {
            throw new ProviderException("Match not found in provider: " + matchId, 404);
        }
        return extractResponse(root, parseMatchSummary(data), null);
    }

    @Override
    public ProviderResponse<NormalizedMatchCentre> getLiveScore(String matchId) {
        JsonNode scorecardRoot = executeGet("/match_scorecard", Map.of("id", matchId), true);
        JsonNode data = scorecardRoot.path("data");
        if (data.isMissingNode() || !data.isObject()) {
            throw new ProviderException("Scorecard not available for match: " + matchId, 404);
        }

        NormalizedMatchSummary summary = parseMatchSummary(data);
        List<NormalizedScorecardInnings> inningsList = parseScorecardInnings(data, summary.format());

        Map<String, List<String>> squads = Map.of();
        try {
            squads = getPlayingXI(matchId).data();
        } catch (ProviderException ex) {
            log.debug("Squad lookup unavailable for {}: {}", matchId, redactApiKey(ex.getMessage(), properties.apiKey()));
        }

        List<NormalizedBallEntry> balls = List.of();
        boolean bbbAvailable = false;
        String bbbNotice = null;
        try {
            ProviderResponse<List<NormalizedBallEntry>> bbbResp = getBallByBall(matchId);
            balls = bbbResp.data();
            bbbAvailable = !balls.isEmpty();
            bbbNotice = bbbResp.notice();
        } catch (ProviderException ex) {
            bbbNotice = "Ball-by-ball feed unavailable from provider for this match ("
                    + redactApiKey(ex.getMessage(), properties.apiKey()) + ")";
        }

        NormalizedMatchCentre centre = buildMatchCentre(
                summary, inningsList, squads, balls, bbbAvailable, bbbNotice);
        return extractResponse(scorecardRoot, centre, bbbNotice);
    }

    @Override
    public ProviderResponse<List<NormalizedBallEntry>> getBallByBall(String matchId) {
        try {
            JsonNode root = executeGet("/match_bbb", Map.of("id", matchId), false);
            JsonNode data = root.path("data");
            JsonNode bbbNode = data.has("bbb") ? data.path("bbb") : data;
            if (!bbbNode.isArray()) {
                return extractResponse(root, List.of(), "Provider did not include ball-by-ball entries for this match");
            }
            List<NormalizedBallEntry> entries = new ArrayList<>();
            for (JsonNode b : bbbNode) {
                int inningsNum = b.path("inning").asInt(b.path("innings").asInt(1));
                int over = b.path("over").asInt(0);
                int ball = b.path("ball").asInt(1);
                String batter = extractPlayerName(b.path("batsman"), b.path("batter").asText(""));
                String bowler = extractPlayerName(b.path("bowler"), "");
                int runs = b.path("runs").asInt(b.path("r").asInt(0));
                boolean wicket = b.path("wicket").asBoolean(false) || b.hasNonNull("dismissal");
                String commentary = b.path("commentary").asText(b.path("text").asText(""));
                String outcome = wicket ? "W" : String.valueOf(runs);
                entries.add(new NormalizedBallEntry(inningsNum, over, ball, batter, bowler, runs, outcome, wicket, commentary));
            }
            return extractResponse(root, List.copyOf(entries), null);
        } catch (ProviderRateLimitException ex) {
            throw ex;
        } catch (ProviderException ex) {
            return ProviderResponse.ok(
                    List.of(),
                    null,
                    null,
                    "Ball-by-ball unavailable: " + redactApiKey(ex.getMessage(), properties.apiKey())
            );
        }
    }

    @Override
    public ProviderResponse<Map<String, List<String>>> getPlayingXI(String matchId) {
        JsonNode root = executeGet("/match_squad", Map.of("id", matchId), false);
        JsonNode data = root.path("data");
        Map<String, List<String>> squads = new LinkedHashMap<>();
        if (data.isArray()) {
            for (JsonNode teamNode : data) {
                String teamName = teamNode.path("teamName").asText(teamNode.path("name").asText("Team"));
                List<String> players = new ArrayList<>();
                JsonNode playersArr = teamNode.path("players");
                if (playersArr.isArray()) {
                    for (JsonNode p : playersArr) {
                        String pName = p.path("name").asText("").trim();
                        if (!pName.isBlank()) {
                            players.add(pName);
                        }
                    }
                }
                squads.put(teamName, List.copyOf(players));
            }
        }
        return extractResponse(root, Map.copyOf(squads), null);
    }

    private JsonNode executeGet(String path, Map<String, String> queryParams, boolean allowRetryOnce) {
        if (!isConfigured()) {
            throw new ProviderException("CRICKET_API_KEY is not configured", 503);
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(path)
                .queryParam("apikey", properties.apiKey());
        queryParams.forEach(builder::queryParam);
        String uriWithKey = builder.build(false).toUriString();

        int maxAttempts = allowRetryOnce ? 2 : 1;
        ProviderException lastError = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (attempt > 1) {
                quotaTracker.recordRetryAttempt();
            } else if (!quotaTracker.isInReservedCall()) {
                quotaTracker.recordOutboundAttempt();
            }
            try {
                String rawJson = restClient.get()
                        .uri(uriWithKey)
                        .retrieve()
                        .body(String.class);
                if (rawJson == null || rawJson.isBlank()) {
                    throw new ProviderException("Empty response from cricket provider on " + path, 502);
                }
                JsonNode root = objectMapper.readTree(rawJson);
                validateProviderStatus(root, path);
                return root;
            } catch (ProviderRateLimitException ex) {
                throw ex;
            } catch (HttpClientErrorException ex) {
                int code = ex.getStatusCode().value();
                if (code == 429) {
                    throw new ProviderRateLimitException("Provider HTTP 429 rate limit exceeded on " + path);
                }
                String safeMsg = redactApiKey(ex.getMessage(), properties.apiKey());
                throw new ProviderException(
                        "Provider client error (" + code + ") on " + path + (safeMsg.isBlank() ? "" : ": " + safeMsg),
                        code
                );
            } catch (HttpServerErrorException | ResourceAccessException ex) {
                String safeMsg = redactApiKey(ex.getMessage(), properties.apiKey());
                lastError = new ProviderException(
                        "Transient provider error on " + path + ": " + safeMsg, 503);
                log.warn("Attempt {}/{} failed for provider endpoint {}: {}", attempt, maxAttempts, path, safeMsg);
            } catch (ProviderException ex) {
                throw ex;
            } catch (Exception ex) {
                String safeMsg = redactApiKey(ex.getMessage(), properties.apiKey());
                throw new ProviderException("Failed to parse provider JSON from " + path + ": " + safeMsg, 502);
            }
        }
        throw lastError != null ? lastError : new ProviderException("Provider request failed on " + path, 503);
    }

    private void validateProviderStatus(JsonNode root, String path) {
        String status = root.path("status").asText("");
        if (!"success".equalsIgnoreCase(status)) {
            String reason = root.path("reason").asText(root.path("message").asText("Unknown provider error"));
            String lower = reason.toLowerCase(Locale.ROOT);
            if (lower.contains("limit") || lower.contains("blocked") || lower.contains("credit") || lower.contains("quota")) {
                throw new ProviderRateLimitException("CricketData rate/quota limit reached: " + reason);
            }
            throw new ProviderException("Provider returned status '" + status + "' on " + path + ": " + reason, 502);
        }
        JsonNode info = root.path("info");
        if (info.isObject() && info.has("hitsToday") && info.has("hitsLimit")) {
            int used = info.path("hitsToday").asInt(0);
            int limit = info.path("hitsLimit").asInt(0);
            if (limit > 0 && used > limit) {
                throw new ProviderRateLimitException("CricketData daily hits limit exceeded (" + used + "/" + limit + ")");
            }
        }
    }

    private List<NormalizedMatchSummary> parseMatchList(JsonNode dataNode) {
        if (!dataNode.isArray()) {
            return List.of();
        }
        List<NormalizedMatchSummary> result = new ArrayList<>();
        for (JsonNode item : dataNode) {
            if (item.isObject()) {
                result.add(parseMatchSummary(item));
            }
        }
        return result;
    }

    private NormalizedMatchSummary parseMatchSummary(JsonNode item) {
        String matchId = item.path("id").asText("");
        String name = item.path("name").asText("Unknown Match");
        MatchFormat format = MatchFormat.fromProviderString(item.path("matchType").asText(""));
        String statusText = item.path("status").asText("Scheduled");
        String venue = item.path("venue").asText(null);
        String seriesId = item.path("series_id").asText(null);
        String seriesName = extractSeriesName(name, item.path("series").asText(null));
        boolean matchStarted = item.path("matchStarted").asBoolean(false);
        boolean matchEnded = item.path("matchEnded").asBoolean(false);

        DiscoveryCategory category;
        if (matchEnded) {
            category = DiscoveryCategory.COMPLETED;
        } else if (matchStarted) {
            category = DiscoveryCategory.LIVE;
        } else {
            category = DiscoveryCategory.UPCOMING;
        }

        Instant startTime = parseInstant(item.path("dateTimeGMT").asText(null), item.path("date").asText(null));

        List<TeamBadge> teams = new ArrayList<>();
        JsonNode teamInfo = item.path("teamInfo");
        if (teamInfo.isArray() && !teamInfo.isEmpty()) {
            for (JsonNode t : teamInfo) {
                teams.add(new TeamBadge(
                        t.path("name").asText("Team"),
                        t.path("shortname").asText(abbreviate(t.path("name").asText("TM"))),
                        t.path("img").asText(null)
                ));
            }
        } else if (item.path("teams").isArray()) {
            for (JsonNode t : item.path("teams")) {
                String tName = t.asText("Team");
                teams.add(new TeamBadge(tName, abbreviate(tName), null));
            }
        }

        List<InningsSummary> scores = new ArrayList<>();
        JsonNode scoreArr = item.path("score");
        if (scoreArr.isArray()) {
            for (int i = 0; i < scoreArr.size(); i++) {
                JsonNode s = scoreArr.get(i);
                String inningLabel = s.path("inning").asText("Innings " + (i + 1));
                int runs = s.has("r") ? s.path("r").asInt(0) : s.path("runs").asInt(0);
                int wickets = s.has("w") ? s.path("w").asInt(0) : s.path("wickets").asInt(0);
                String oversRaw = s.has("o") ? s.path("o").asText("0.0") : s.path("overs").asText("0.0");
                int legalBalls = MatchFormat.parseOversToLegalBalls(oversRaw);
                String oversFormatted = MatchFormat.formatLegalBallsAsOvers(legalBalls);
                boolean declared = s.path("declared").asBoolean(false);
                String battingTeam = inferTeamFromInningLabel(inningLabel, teams);
                scores.add(new InningsSummary(
                        inningLabel, i + 1, battingTeam, runs, wickets, oversFormatted, legalBalls, declared));
            }
        }

        return new NormalizedMatchSummary(
                matchId,
                name,
                format,
                seriesName,
                seriesId,
                List.copyOf(teams),
                venue,
                startTime,
                statusText,
                category,
                List.copyOf(scores),
                matchStarted,
                matchEnded,
                "PROVIDER_LIVE"
        );
    }

    private List<NormalizedScorecardInnings> parseScorecardInnings(JsonNode data, MatchFormat format) {
        JsonNode scorecardNode = data.path("scorecard");
        if (!scorecardNode.isArray()) {
            return List.of();
        }
        List<InningsSummary> summaryScores = parseMatchSummary(data).scores();
        List<TeamBadge> teams = parseMatchSummary(data).teams();

        List<NormalizedScorecardInnings> list = new ArrayList<>();
        for (int i = 0; i < scorecardNode.size(); i++) {
            JsonNode inn = scorecardNode.get(i);
            String label = inn.path("inning").asText("Innings " + (i + 1));
            String battingTeam = inn.hasNonNull("team")
                    ? inn.path("team").asText()
                    : inferTeamFromInningLabel(label, teams);
            String bowlingTeam = teams.stream()
                    .map(TeamBadge::name)
                    .filter(t -> !t.equalsIgnoreCase(battingTeam))
                    .findFirst()
                    .orElse("Opponent");

            List<NormalizedBatterLine> batters = new ArrayList<>();
            if (inn.path("batting").isArray()) {
                for (JsonNode b : inn.path("batting")) {
                    String bName = extractPlayerName(b.path("batsman"), b.path("name").asText("Batter"));
                    String dismissal = b.path("dismissal-text").asText(
                            b.path("dismissal").asText(b.path("dismissal-info").asText("not out")));
                    boolean isOut = dismissal != null
                            && !dismissal.isBlank()
                            && !dismissal.equalsIgnoreCase("not out")
                            && !dismissal.equalsIgnoreCase("batting");
                    int r = b.path("r").asInt(b.path("R").asInt(0));
                    int balls = b.path("b").asInt(b.path("B").asInt(0));
                    int fours = b.path("4s").asInt(0);
                    int sixes = b.path("6s").asInt(0);
                    double sr = b.has("sr") ? b.path("sr").asDouble(0.0)
                            : (balls > 0 ? Math.round((r * 1000.0) / balls) / 10.0 : 0.0);
                    batters.add(new NormalizedBatterLine(bName, dismissal, r, balls, fours, sixes, sr, isOut));
                }
            }

            List<NormalizedBowlerLine> bowlers = new ArrayList<>();
            if (inn.path("bowling").isArray()) {
                for (JsonNode bw : inn.path("bowling")) {
                    String bwName = extractPlayerName(bw.path("bowler"), bw.path("name").asText("Bowler"));
                    String oversText = bw.has("o") ? bw.path("o").asText("0.0") : bw.path("O").asText("0.0");
                    int legalBalls = MatchFormat.parseOversToLegalBalls(oversText);
                    int m = bw.path("m").asInt(bw.path("M").asInt(0));
                    int r = bw.path("r").asInt(bw.path("R").asInt(0));
                    int w = bw.path("w").asInt(bw.path("W").asInt(0));
                    double eco = bw.has("eco") ? bw.path("eco").asDouble(0.0)
                            : (legalBalls > 0 ? Math.round((r * 600.0) / legalBalls) / 100.0 : 0.0);
                    int wides = bw.path("wides").asInt(bw.path("wd").asInt(0));
                    int noBalls = bw.path("no-balls").asInt(bw.path("nb").asInt(0));
                    Integer maxOvers = format.maxOversPerBowler();
                    Integer remBalls = maxOvers != null ? Math.max(0, maxOvers * 6 - legalBalls) : null;
                    String remOvers = remBalls != null ? MatchFormat.formatLegalBallsAsOvers(remBalls) : null;
                    bowlers.add(new NormalizedBowlerLine(
                            bwName,
                            MatchFormat.formatLegalBallsAsOvers(legalBalls),
                            legalBalls,
                            m,
                            r,
                            w,
                            eco,
                            wides,
                            noBalls,
                            maxOvers,
                            remBalls,
                            remOvers
                    ));
                }
            }

            List<NormalizedFallOfWicket> fows = new ArrayList<>();
            JsonNode fowNode = inn.has("fow") ? inn.path("fow") : inn.path("fallofwickets");
            if (fowNode.isArray()) {
                for (int idx = 0; idx < fowNode.size(); idx++) {
                    JsonNode f = fowNode.get(idx);
                    fows.add(new NormalizedFallOfWicket(
                            idx + 1,
                            extractPlayerName(f.path("batsman"), f.path("name").asText("Batter")),
                            f.path("score").asInt(f.path("r").asInt(0)),
                            f.path("overs").asText(f.path("o").asText("0.0"))
                    ));
                }
            }

            InningsSummary matchedSummary = i < summaryScores.size() ? summaryScores.get(i) : null;
            int totalRuns = matchedSummary != null
                    ? matchedSummary.runs()
                    : inn.path("totals").path("R").asInt(batters.stream().mapToInt(NormalizedBatterLine::runs).sum());
            int totalWickets = matchedSummary != null
                    ? matchedSummary.wickets()
                    : (int) batters.stream().filter(NormalizedBatterLine::out).count();
            int totalLegalBalls = matchedSummary != null
                    ? matchedSummary.legalBalls()
                    : bowlers.stream().mapToInt(NormalizedBowlerLine::legalBalls).sum();
            String oversDisplay = MatchFormat.formatLegalBallsAsOvers(totalLegalBalls);

            list.add(new NormalizedScorecardInnings(
                    i + 1,
                    label,
                    battingTeam,
                    bowlingTeam,
                    totalRuns,
                    totalWickets,
                    oversDisplay,
                    totalLegalBalls,
                    List.copyOf(batters),
                    List.copyOf(bowlers),
                    List.copyOf(fows)
            ));
        }
        return list;
    }

    private NormalizedMatchCentre buildMatchCentre(
            NormalizedMatchSummary summary,
            List<NormalizedScorecardInnings> inningsList,
            Map<String, List<String>> squads,
            List<NormalizedBallEntry> balls,
            boolean bbbAvailable,
            String bbbNotice
    ) {
        Integer maxOvers = summary.format().maxOversPerInnings();
        int currentInningsNum = inningsList.isEmpty()
                ? (summary.scores().isEmpty() ? 1 : summary.scores().size())
                : inningsList.size();

        NormalizedScorecardInnings currentInn = inningsList.isEmpty()
                ? null
                : inningsList.get(inningsList.size() - 1);
        InningsSummary currentSummaryScore = summary.scores().isEmpty()
                ? null
                : summary.scores().get(summary.scores().size() - 1);

        int runs = currentInn != null ? currentInn.runs() : (currentSummaryScore != null ? currentSummaryScore.runs() : 0);
        int wickets = currentInn != null ? currentInn.wickets() : (currentSummaryScore != null ? currentSummaryScore.wickets() : 0);
        int legalBalls = currentInn != null ? currentInn.legalBalls() : (currentSummaryScore != null ? currentSummaryScore.legalBalls() : 0);
        String overs = MatchFormat.formatLegalBallsAsOvers(legalBalls);
        String battingTeam = currentInn != null ? currentInn.battingTeam()
                : (currentSummaryScore != null ? currentSummaryScore.battingTeam()
                : (!summary.teams().isEmpty() ? summary.teams().get(0).name() : "Team A"));
        String bowlingTeam = currentInn != null ? currentInn.bowlingTeam()
                : summary.teams().stream().map(TeamBadge::name)
                .filter(t -> !t.equalsIgnoreCase(battingTeam)).findFirst().orElse("Team B");

        Integer ballsRemaining = maxOvers != null ? Math.max(0, maxOvers * 6 - legalBalls) : null;
        Integer wicketsRemaining = Math.max(0, 10 - wickets);

        Integer target = null;
        Integer runsRequired = null;
        Double requiredRunRate = null;
        if ((summary.format() == MatchFormat.T20 || summary.format() == MatchFormat.ODI) && currentInningsNum == 2) {
            int inn1Runs = !inningsList.isEmpty() ? inningsList.get(0).runs()
                    : (!summary.scores().isEmpty() ? summary.scores().get(0).runs() : 0);
            target = inn1Runs + 1;
            runsRequired = Math.max(0, target - runs);
            if (ballsRemaining != null && ballsRemaining > 0) {
                requiredRunRate = Math.round((runsRequired * 600.0) / ballsRemaining) / 100.0;
            }
        } else if (summary.format() == MatchFormat.TEST && currentInningsNum == 4 && inningsList.size() >= 3) {
            int priorBattingTotal = 0;
            int priorBowlingTotal = 0;
            for (int i = 0; i < 3; i++) {
                NormalizedScorecardInnings sc = inningsList.get(i);
                if (sc.battingTeam().equalsIgnoreCase(battingTeam)) {
                    priorBattingTotal += sc.runs();
                } else {
                    priorBowlingTotal += sc.runs();
                }
            }
            if (priorBowlingTotal >= priorBattingTotal) {
                target = (priorBowlingTotal - priorBattingTotal) + 1;
                runsRequired = Math.max(0, target - runs);
            }
        }

        Double currentRunRate = legalBalls > 0 ? Math.round((runs * 600.0) / legalBalls) / 100.0 : 0.0;

        List<NormalizedBatterLine> currentBatters = currentInn != null
                ? currentInn.batting().stream().filter(b -> !b.out()).limit(2).toList()
                : List.of();
        NormalizedBowlerLine currentBowler = currentInn != null && !currentInn.bowling().isEmpty()
                ? currentInn.bowling().stream()
                .filter(bw -> bw.legalBalls() % 6 != 0)
                .findFirst()
                .orElse(currentInn.bowling().get(currentInn.bowling().size() - 1))
                : null;

        List<NormalizedBowlerLine> bowlingQuota = currentInn != null
                ? computeFullBowlingQuota(currentInn.bowling(), squads.getOrDefault(bowlingTeam, List.of()), summary.format())
                : List.of();

        List<String> xiA = !summary.teams().isEmpty()
                ? squads.getOrDefault(summary.teams().get(0).name(), List.of())
                : List.of();
        List<String> xiB = summary.teams().size() > 1
                ? squads.getOrDefault(summary.teams().get(1).name(), List.of())
                : List.of();

        List<NormalizedBallEntry> recentDeliveries = balls.size() > 18
                ? balls.subList(balls.size() - 18, balls.size())
                : balls;

        return new NormalizedMatchCentre(
                summary,
                currentInningsNum,
                battingTeam,
                bowlingTeam,
                runs,
                wickets,
                legalBalls,
                overs,
                maxOvers,
                ballsRemaining,
                target,
                runsRequired,
                currentRunRate,
                requiredRunRate,
                wicketsRemaining,
                currentBatters,
                currentBowler,
                inningsList,
                bowlingQuota,
                recentDeliveries,
                xiA,
                xiB,
                bbbAvailable,
                "PROVIDER_LIVE",
                Instant.now(),
                FreshnessStatus.FRESH,
                bbbNotice
        );
    }

    private List<NormalizedBowlerLine> computeFullBowlingQuota(
            List<NormalizedBowlerLine> bowled,
            List<String> squadPlayers,
            MatchFormat format
    ) {
        Map<String, NormalizedBowlerLine> byName = new LinkedHashMap<>();
        for (NormalizedBowlerLine bw : bowled) {
            byName.put(bw.name(), bw);
        }
        Integer maxOvers = format.maxOversPerBowler();
        if (squadPlayers != null) {
            for (String player : squadPlayers) {
                byName.putIfAbsent(player, new NormalizedBowlerLine(
                        player,
                        "0.0",
                        0,
                        0,
                        0,
                        0,
                        0.0,
                        0,
                        0,
                        maxOvers,
                        maxOvers != null ? maxOvers * 6 : null,
                        maxOvers != null ? MatchFormat.formatLegalBallsAsOvers(maxOvers * 6) : "Unlimited"
                ));
            }
        }
        return List.copyOf(byName.values());
    }

    private <T> ProviderResponse<T> extractResponse(JsonNode root, T data, String notice) {
        JsonNode info = root.path("info");
        Integer hitsToday = info.has("hitsToday") ? info.path("hitsToday").asInt() : null;
        Integer hitsLimit = info.has("hitsLimit") ? info.path("hitsLimit").asInt() : null;
        return ProviderResponse.ok(data, hitsToday, hitsLimit, notice);
    }

    private static String extractPlayerName(JsonNode node, String fallback) {
        if (node.isObject()) {
            return node.path("name").asText(fallback).trim();
        }
        if (node.isTextual()) {
            return node.asText(fallback).trim();
        }
        return fallback;
    }

    private static String extractSeriesName(String matchName, String explicitSeries) {
        if (explicitSeries != null && !explicitSeries.isBlank()) {
            return explicitSeries.trim();
        }
        int commaIdx = matchName.indexOf(',');
        if (commaIdx > 0 && commaIdx + 1 < matchName.length()) {
            return matchName.substring(commaIdx + 1).trim();
        }
        return "Cricket Match";
    }

    private static String inferTeamFromInningLabel(String inningLabel, List<TeamBadge> teams) {
        String lower = inningLabel.toLowerCase(Locale.ROOT);
        for (TeamBadge badge : teams) {
            if (lower.contains(badge.name().toLowerCase(Locale.ROOT))) {
                return badge.name();
            }
        }
        int idx = inningLabel.toLowerCase(Locale.ROOT).indexOf(" inning");
        return idx > 0 ? inningLabel.substring(0, idx).trim() : inningLabel;
    }

    private static String abbreviate(String teamName) {
        String[] parts = teamName.trim().split("\\s+");
        if (parts.length == 1) {
            return teamName.substring(0, Math.min(3, teamName.length())).toUpperCase(Locale.ROOT);
        }
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty() && sb.length() < 4) {
                sb.append(Character.toUpperCase(p.charAt(0)));
            }
        }
        return sb.toString();
    }

    private static Instant parseInstant(String dateTimeGmt, String dateOnly) {
        if (dateTimeGmt != null && !dateTimeGmt.isBlank()) {
            try {
                if (dateTimeGmt.endsWith("Z") || dateTimeGmt.contains("+")) {
                    return Instant.parse(dateTimeGmt);
                }
                return LocalDateTime.parse(dateTimeGmt).toInstant(ZoneOffset.UTC);
            } catch (Exception ignored) {
            }
        }
        if (dateOnly != null && !dateOnly.isBlank()) {
            try {
                return LocalDate.parse(dateOnly).atStartOfDay().toInstant(ZoneOffset.UTC);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    static String redactApiKey(String rawMessage, String configuredApiKey) {
        if (rawMessage == null) {
            return "";
        }
        String sanitized = API_KEY_QUERY_PATTERN.matcher(rawMessage).replaceAll("$1[REDACTED]");
        if (configuredApiKey != null && !configuredApiKey.isBlank()) {
            sanitized = sanitized.replace(configuredApiKey, "[REDACTED]");
        }
        return sanitized;
    }
}
