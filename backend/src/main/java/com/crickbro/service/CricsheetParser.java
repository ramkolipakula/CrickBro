package com.crickbro.service;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Parses Cricsheet JSON (v1.0.0 / v1.1.0) across T20, ODI, and Test formats
 * into sequential BallEvent domain objects and rich match/player metadata.
 */
@Component
public class CricsheetParser {

    public static final int DEFAULT_BALLS_PER_OVER = 6;
    public static final int MAX_EXTERNAL_MATCH_ID_LENGTH = 120;
    private static final Pattern NUMERIC_MATCH_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
    private static final Pattern LEADING_ZERO_NUMERIC_PATTERN = Pattern.compile("^0[0-9]+$");
    private static final Pattern LEADING_NUMERIC_PREFIX_PATTERN = Pattern.compile("(?i)^([1-9][0-9]{4,})_(?:v|rev)[1-9][0-9]*$");
    private static final ObjectMapper CANONICAL_MAPPER = new ObjectMapper();

    private final ObjectMapper objectMapper;

    public CricsheetParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode readJsonTree(String jsonContent) {
        String cleaned = stripBom(jsonContent);
        if (cleaned.isBlank()) {
            throw new IllegalArgumentException("Invalid Cricsheet JSON payload: empty content");
        }
        try {
            JsonNode root = objectMapper.readTree(cleaned);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("Invalid Cricsheet JSON payload: root must be a JSON object");
            }
            return root;
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid Cricsheet JSON payload: malformed JSON syntax", e);
        }
    }

    public ParsedCricsheetMatch parse(String jsonContent, UUID matchId) {
        JsonNode root = readJsonTree(jsonContent);
        return parse(root, computeCanonicalJsonSha256(root), matchId);
    }

    public ParsedCricsheetMatch parse(JsonNode root, String canonicalSha256, UUID matchId) {
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Invalid Cricsheet JSON payload: root must be a JSON object");
        }
        String resolvedSha = (canonicalSha256 != null && !canonicalSha256.isBlank())
                ? canonicalSha256
                : computeCanonicalJsonSha256(root);

        JsonNode metaNode = root.path("meta");
        String dataVersion = metaNode.hasNonNull("data_version") ? trimToNull(metaNode.get("data_version").asText()) : null;
        String createdDate = metaNode.hasNonNull("created") ? trimToNull(metaNode.get("created").asText()) : null;
        Integer revision = metaNode.has("revision") && metaNode.get("revision").isInt()
                ? metaNode.get("revision").asInt()
                : null;

        JsonNode info = root.path("info");
        if (info.isMissingNode() || !info.isObject()) {
            throw new IllegalArgumentException("Cricsheet JSON missing 'info' object");
        }

        String rawMatchType = info.path("match_type").asText("").trim().toUpperCase(Locale.ROOT);
        MatchFormat format = resolveCricsheetFormat(rawMatchType);
        String teamType = info.hasNonNull("team_type") ? lowerTrimToNull(info.get("team_type").asText()) : null;
        String gender = info.hasNonNull("gender") ? lowerTrimToNull(info.get("gender").asText()) : null;
        String city = info.hasNonNull("city") ? trimToNull(info.get("city").asText()) : null;

        int ballsPerOver = DEFAULT_BALLS_PER_OVER;
        if (info.hasNonNull("balls_per_over")) {
            JsonNode bpoNode = info.get("balls_per_over");
            if (!bpoNode.isInt() || bpoNode.asInt() < 1 || bpoNode.asInt() > 20) {
                throw new UnsupportedCricketRuleException("Unsupported info.balls_per_over value: " + bpoNode.asText());
            }
            ballsPerOver = bpoNode.asInt();
        }
        boolean missingDataFlagged = hasNonEmptyNode(info.path("missing"));
        List<String> missingFields = extractMissingFields(info.path("missing"));

        JsonNode teamsNode = info.path("teams");
        if (!teamsNode.isArray() || teamsNode.size() != 2) {
            throw new IllegalArgumentException("Cricsheet 'info.teams' must contain exactly 2 teams");
        }
        String teamA = teamsNode.get(0).asText().trim();
        String teamB = teamsNode.get(1).asText().trim();
        if (teamA.isBlank() || teamB.isBlank() || teamA.equalsIgnoreCase(teamB)) {
            throw new IllegalArgumentException("Cricsheet 'info.teams' must contain two distinct non-empty teams");
        }

        Integer oversPerInnings = null;
        Integer daysScheduled = null;
        if (format == MatchFormat.TEST) {
            daysScheduled = info.has("days") && info.get("days").isInt() ? info.get("days").asInt() : 5;
        } else {
            int defaultOvers = format == MatchFormat.ODI ? 50 : 20;
            int oversVal = info.path("overs").asInt(defaultOvers);
            if (oversVal < 1 || oversVal > 100) {
                throw new UnsupportedCricketRuleException("Unsupported info.overs value: " + oversVal);
            }
            oversPerInnings = oversVal;
        }

        String venue = info.hasNonNull("venue") ? info.get("venue").asText().trim() : null;
        String competition = info.path("event").path("name").isTextual()
                ? info.path("event").path("name").asText().trim()
                : null;
        String matchNumber = null;
        JsonNode eventNode = info.path("event");
        if (eventNode.hasNonNull("match_number")) {
            matchNumber = eventNode.get("match_number").asText().trim();
        } else if (eventNode.hasNonNull("stage")) {
            matchNumber = eventNode.get("stage").asText().trim();
        }
        String season = info.hasNonNull("season") ? info.get("season").asText().trim() : null;

        LocalDate matchDate = null;
        boolean invalidDateFlagged = false;
        JsonNode datesNode = info.path("dates");
        if (!datesNode.isMissingNode() && !datesNode.isNull()) {
            if (datesNode.isArray()) {
                for (int dIdx = 0; dIdx < datesNode.size(); dIdx++) {
                    JsonNode entryNode = datesNode.get(dIdx);
                    String rawDate = entryNode != null && entryNode.isTextual() ? entryNode.asText("").trim() : "";
                    if (rawDate.isEmpty()) {
                        if (dIdx == 0) {
                            matchDate = null;
                        }
                        invalidDateFlagged = true;
                        continue;
                    }
                    try {
                        LocalDate parsedDate = LocalDate.parse(rawDate);
                        if (dIdx == 0) {
                            matchDate = parsedDate;
                        }
                    } catch (Exception ignored) {
                        if (dIdx == 0) {
                            matchDate = null;
                        }
                        invalidDateFlagged = true;
                    }
                }
            } else {
                invalidDateFlagged = true;
            }
        }

        Map<String, List<String>> playersByTeam = parsePlayersByTeam(info.path("players"));
        Map<String, String> registryPeople = parseRegistryPeople(info.path("registry").path("people"));
        OutcomeInfo outcome = parseOutcome(info.path("outcome"));

        CricsheetMetadata metadata = new CricsheetMetadata(
                dataVersion,
                createdDate,
                revision,
                rawMatchType,
                teamType,
                gender,
                city,
                ballsPerOver,
                outcome.method(),
                outcome.tieBreakerWinner(),
                outcome.byRuns(),
                outcome.byWickets(),
                outcome.byInnings(),
                missingDataFlagged,
                invalidDateFlagged,
                missingFields,
                outcome.tieBreakerMethod()
        );

        JsonNode tossNode = info.path("toss");
        String tossWinnerTeam = tossNode.hasNonNull("winner") ? trimToNull(tossNode.get("winner").asText()) : null;
        String tossDecision = tossNode.hasNonNull("decision") ? trimToNull(tossNode.get("decision").asText()) : null;
        String playerOfMatch = null;
        JsonNode pomNode = info.path("player_of_match");
        if (pomNode.isArray() && !pomNode.isEmpty() && pomNode.get(0).isTextual()) {
            playerOfMatch = trimToNull(pomNode.get(0).asText());
        }

        JsonNode inningsArray = root.path("innings");
        if (!inningsArray.isArray() || inningsArray.isEmpty()) {
            throw new IllegalArgumentException("Cricsheet JSON missing 'innings' array");
        }

        List<JsonNode> regulationInnings = new ArrayList<>();
        List<JsonNode> superOverInnings = new ArrayList<>();
        for (JsonNode inn : inningsArray) {
            if (inn.path("super_over").asBoolean(false)) {
                superOverInnings.add(inn);
                continue;
            }
            regulationInnings.add(inn);
        }

        int maxAllowedInnings = format == MatchFormat.TEST ? 4 : 2;
        if (regulationInnings.isEmpty() || regulationInnings.size() > maxAllowedInnings) {
            throw new UnsupportedCricketRuleException(
                    "Expected 1 to " + maxAllowedInnings + " regulation " + format + " innings, found " + regulationInnings.size());
        }

        String battingFirstTeam = regulationInnings.get(0).path("team").asText().trim();
        if (!battingFirstTeam.equals(teamA) && !battingFirstTeam.equals(teamB)) {
            throw new IllegalArgumentException("First innings batting team '" + battingFirstTeam + "' not in info.teams");
        }
        if (format != MatchFormat.TEST && regulationInnings.size() == 2) {
            String secondBattingTeam = regulationInnings.get(1).path("team").asText().trim();
            String expectedSecond = battingFirstTeam.equals(teamA) ? teamB : teamA;
            if (!secondBattingTeam.equals(expectedSecond)) {
                throw new IllegalArgumentException(
                        "Second innings batting team '" + secondBattingTeam + "' does not match expected '" + expectedSecond + "'");
            }
        }

        List<ParsedInningsMeta> inningsMetadata = new ArrayList<>();
        Map<Integer, RawInningsSummary> rawInningsSummaries = new LinkedHashMap<>();
        List<BallEvent> events = new ArrayList<>();
        List<ParsedReplacement> replacements = new ArrayList<>();
        java.util.Set<DeliveryKey> nonBoundaryDeliveries = new java.util.LinkedHashSet<>();
        Instant baseTimestamp = matchDate != null
                ? matchDate.atStartOfDay().toInstant(java.time.ZoneOffset.UTC)
                : null;

        int effectiveBpo = ballsPerOver > 0 ? ballsPerOver : DEFAULT_BALLS_PER_OVER;
        int globalOrder = 0;
        for (int innIdx = 0; innIdx < regulationInnings.size(); innIdx++) {
            int inningsNumber = innIdx + 1;
            JsonNode innNode = regulationInnings.get(innIdx);
            String innBattingTeam = innNode.path("team").asText().trim();
            if (!innBattingTeam.equals(teamA) && !innBattingTeam.equals(teamB)) {
                throw new IllegalArgumentException("Innings " + inningsNumber + " batting team '" + innBattingTeam + "' not in info.teams");
            }
            String innBowlingTeam = innBattingTeam.equals(teamA) ? teamB : teamA;
            boolean declared = innNode.path("declared").asBoolean(false);
            boolean forfeited = innNode.path("forfeited").asBoolean(false);
            boolean followOn = format == MatchFormat.TEST
                    && inningsNumber == 3
                    && innBattingTeam.equals(regulationInnings.get(1).path("team").asText().trim());
            Integer targetRuns = innNode.path("target").hasNonNull("runs")
                    ? innNode.path("target").path("runs").asInt()
                    : null;
            Integer revisedMaxLegalBalls = parseTargetOversToLegalBalls(innNode.path("target").path("overs"));
            Double targetOvers = legalBallsToDisplayOvers(revisedMaxLegalBalls);

            inningsMetadata.add(new ParsedInningsMeta(
                    inningsNumber, innBattingTeam, innBowlingTeam, declared, forfeited, followOn, targetRuns, false, 0, targetOvers, revisedMaxLegalBalls));
            rawInningsSummaries.put(inningsNumber, computeRawInningsSummary(innNode, inningsNumber, false, 0, innBattingTeam));

            JsonNode oversNode = innNode.path("overs");
            if (!oversNode.isArray()) {
                continue;
            }

            List<RawDelivery> rawDeliveries = new ArrayList<>();
            for (JsonNode overNode : oversNode) {
                if (!overNode.has("over") || !overNode.get("over").isInt()) {
                    throw new IllegalArgumentException("Cricsheet over entry missing integer 'over' field");
                }
                int overNum = overNode.get("over").asInt();
                if (overNum < 0) {
                    throw new IllegalArgumentException("Cricsheet over number cannot be negative: " + overNum);
                }
                JsonNode deliveries = overNode.path("deliveries");
                if (!deliveries.isArray()) {
                    throw new IllegalArgumentException("Cricsheet over " + overNum + " missing 'deliveries' array");
                }
                for (JsonNode del : deliveries) {
                    rawDeliveries.add(new RawDelivery(overNum, del));
                }
            }

            int legalBallsSoFar = 0;
            for (int i = 0; i < rawDeliveries.size(); i++) {
                RawDelivery current = rawDeliveries.get(i);
                JsonNode del = current.node();
                int seq = i + 1;
                globalOrder++;

                String batter = requiredText(del, "batter");
                String nonStriker = requiredText(del, "non_striker");
                String bowler = requiredText(del, "bowler");

                JsonNode runsNode = del.path("runs");
                if (!runsNode.isObject()) {
                    throw new IllegalArgumentException("Cricsheet delivery missing 'runs' object");
                }
                int batterRuns = runsNode.path("batter").asInt(-1);
                int extrasTotal = runsNode.path("extras").asInt(-1);
                if (batterRuns < 0 || extrasTotal < 0) {
                    throw new IllegalArgumentException("Cricsheet delivery has invalid negative or missing batter/extras runs");
                }
                if (runsNode.has("total") && runsNode.get("total").asInt(-1) != batterRuns + extrasTotal) {
                    throw new IllegalArgumentException("Cricsheet delivery runs.total does not equal batter + extras");
                }
                if (parseNonBoundaryFlag(runsNode)) {
                    nonBoundaryDeliveries.add(new DeliveryKey(inningsNumber, false, 0, seq));
                }
                replacements.addAll(parseDeliveryReplacements(
                        del.path("replacements"), inningsNumber, false, 0, seq, teamA, teamB
                ));

                ExtrasBreakdown extras = resolveExtrasBreakdown(del.path("extras"), extrasTotal);
                boolean legalDelivery = extras.primaryType().isLegalDelivery();
                int ballNumber = (legalBallsSoFar % effectiveBpo) + 1;
                if (legalDelivery) {
                    legalBallsSoFar++;
                }

                boolean wicket = false;
                DismissalType dismissalType = null;
                String dismissedBatter = null;
                String nextBatter = null;
                String fielderNames = null;

                JsonNode wicketsNode = del.path("wickets");
                if (wicketsNode.isArray() && !wicketsNode.isEmpty()) {
                    if (wicketsNode.size() > 1) {
                        throw new UnsupportedCricketRuleException("Multiple dismissals on a single delivery are not supported");
                    }
                    wicket = true;
                    JsonNode wNode = wicketsNode.get(0);
                    dismissalType = DismissalType.fromCricsheetKind(wNode.path("kind").asText(""));
                    dismissedBatter = requiredText(wNode, "player_out");
                    nextBatter = inferNextBatter(rawDeliveries, i, batter, nonStriker, dismissedBatter);
                    fielderNames = extractFielderNames(wNode.path("fielders"));
                }

                String idempotencyKey = "replay-" + matchId + "-inn-" + inningsNumber + "-seq-" + seq;
                events.add(new BallEvent(
                        UUID.randomUUID(),
                        idempotencyKey,
                        matchId,
                        inningsNumber,
                        seq,
                        current.overNumber(),
                        ballNumber,
                        batter,
                        nonStriker,
                        bowler,
                        batterRuns,
                        extrasTotal,
                        extras.primaryType(),
                        batterRuns + extrasTotal,
                        legalDelivery,
                        wicket,
                        dismissalType,
                        dismissedBatter,
                        nextBatter,
                        baseTimestamp != null ? baseTimestamp.plusSeconds(globalOrder * 30L) : null,
                        extras.wides(),
                        extras.noballs(),
                        extras.byes(),
                        extras.legbyes(),
                        extras.penalty(),
                        fielderNames,
                        null, null, null, null
                ));
            }
        }

        List<ParsedInningsMeta> superOverMeta = parseSuperOverMetadata(superOverInnings, teamA, teamB);
        Map<Integer, RawInningsSummary> rawSuperOverSummaries = parseRawSuperOverSummaries(superOverInnings);
        List<ParsedSuperOverEvent> superOverDeliveries = parseSuperOverEvents(
                superOverInnings, matchId, baseTimestamp, effectiveBpo, teamA, teamB, replacements, nonBoundaryDeliveries
        );
        List<BallEvent> superOverEvents = superOverDeliveries.stream().map(ParsedSuperOverEvent::event).toList();

        return new ParsedCricsheetMatch(
                teamA,
                teamB,
                battingFirstTeam,
                venue,
                matchDate,
                oversPerInnings,
                format,
                competition,
                season,
                matchNumber,
                daysScheduled,
                outcome.outcomeType(),
                outcome.winnerTeam(),
                outcome.resultSummary(),
                playersByTeam,
                registryPeople,
                List.copyOf(inningsMetadata),
                resolvedSha,
                List.copyOf(events),
                superOverMeta,
                superOverEvents,
                superOverDeliveries,
                tossWinnerTeam,
                tossDecision,
                playerOfMatch,
                metadata,
                Collections.unmodifiableMap(rawInningsSummaries),
                Collections.unmodifiableMap(rawSuperOverSummaries),
                List.copyOf(replacements),
                Collections.unmodifiableSet(new java.util.LinkedHashSet<>(nonBoundaryDeliveries))
        );
    }

    public static String stripBom(String content) {
        if (content == null) {
            return "";
        }
        String trimmed = content.trim();
        if (!trimmed.isEmpty() && trimmed.charAt(0) == '\uFEFF') {
            return trimmed.substring(1).trim();
        }
        return trimmed;
    }

    /**
     * Computes a deterministic SHA-256 hash. For JSON object/array inputs, canonicalizes
     * recursively by sorting object keys (preserving array order) and serializing compact UTF-8
     * so whitespace, CRLF/LF, BOM, and key-order differences produce identical hashes.
     */
    public static String computeSha256(String content) {
        String cleaned = stripBom(content);
        if (cleaned.startsWith("{") || cleaned.startsWith("[")) {
            try {
                JsonNode parsed = CANONICAL_MAPPER.readTree(cleaned);
                if (parsed != null && (parsed.isObject() || parsed.isArray())) {
                    return computeCanonicalJsonSha256(parsed);
                }
            } catch (IOException ignored) {
                // Fall back to trimmed UTF-8 bytes for non-JSON strings
            }
        }
        return sha256Hex(cleaned.getBytes(StandardCharsets.UTF_8));
    }

    public static String computeCanonicalJsonSha256(JsonNode root) {
        try {
            JsonNode canonical = canonicalizeNode(root);
            byte[] bytes = CANONICAL_MAPPER.writeValueAsBytes(canonical);
            return sha256Hex(bytes);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to serialize canonical JSON for SHA-256", e);
        }
    }

    private static JsonNode canonicalizeNode(JsonNode node) {
        if (node == null || node.isNull() || node.isValueNode()) {
            return node;
        }
        if (node.isObject()) {
            TreeMap<String, JsonNode> sorted = new TreeMap<>();
            var fields = node.fields();
            while (fields.hasNext()) {
                var entry = fields.next();
                sorted.put(entry.getKey(), canonicalizeNode(entry.getValue()));
            }
            ObjectNode out = CANONICAL_MAPPER.createObjectNode();
            for (var entry : sorted.entrySet()) {
                out.set(entry.getKey(), entry.getValue());
            }
            return out;
        }
        if (node.isArray()) {
            ArrayNode arr = CANONICAL_MAPPER.createArrayNode();
            for (JsonNode child : node) {
                arr.add(canonicalizeNode(child));
            }
            return arr;
        }
        return node;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Normalizes an upload path/filename into canonical match identity:
     * strips directory prefixes and trailing .json; official numeric Cricsheet IDs
     * populate both externalMatchId and cricsheetMatchId. Never invents fallback IDs
     * for blank filenames and never truncates oversized canonical IDs.
     */
    public static CanonicalMatchIdentity normalizeMatchIdentity(String sourceName, String payloadSha256) {
        if (sourceName == null || sourceName.isBlank()) {
            throw new IllegalArgumentException("Ambiguous or missing Cricsheet match identity: sourceName is blank");
        }
        String normalized = sourceName.trim().replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String baseName = slash >= 0 && slash + 1 < normalized.length()
                ? normalized.substring(slash + 1).trim()
                : normalized;
        if (baseName.toLowerCase(Locale.ROOT).endsWith(".json")) {
            baseName = baseName.substring(0, baseName.length() - 5).trim();
        }
        if (baseName.isBlank()) {
            throw new IllegalArgumentException("Ambiguous or missing Cricsheet match identity after normalization: " + sourceName);
        }
        if (baseName.length() > MAX_EXTERNAL_MATCH_ID_LENGTH) {
            throw new IllegalArgumentException(
                    "Canonical match identifier exceeds maximum length of " + MAX_EXTERNAL_MATCH_ID_LENGTH
                            + " characters (refusing unsafe truncation): " + baseName.substring(0, 32) + "..."
            );
        }
        if (LEADING_ZERO_NUMERIC_PATTERN.matcher(baseName).matches()) {
            throw new IllegalArgumentException(
                    "Ambiguous leading-zero numeric Cricsheet match identifier rejected: " + baseName
            );
        }
        if (NUMERIC_MATCH_ID_PATTERN.matcher(baseName).matches()) {
            return new CanonicalMatchIdentity(baseName, baseName, baseName);
        }
        var prefixMatcher = LEADING_NUMERIC_PREFIX_PATTERN.matcher(baseName);
        String numericCandidate = prefixMatcher.matches() ? prefixMatcher.group(1) : null;
        return new CanonicalMatchIdentity(baseName, null, numericCandidate);
    }

    /**
     * Computes an independent innings summary directly from the raw Cricsheet JSON node
     * prior to MatchEngine replay.
     */
    private static RawInningsSummary computeRawInningsSummary(
            JsonNode innNode,
            int inningsNumber,
            boolean isSuperOver,
            int superOverRound,
            String battingTeam
    ) {
        int runs = 0;
        int teamWickets = 0;
        int allDismissals = 0;
        int legalBalls = 0;
        int totalDeliveries = 0;
        int absentHurtCount = 0;
        boolean hasReplacements = false;
        int replacementCount = 0;
        boolean hasNonBoundaryRuns = false;
        int nonBoundaryCount = 0;

        JsonNode absentHurtNode = innNode.path("absent_hurt");
        if (absentHurtNode.isArray()) {
            absentHurtCount = absentHurtNode.size();
        }
        boolean hasInningsPenaltyRuns = hasPositivePenaltyRuns(innNode.path("penalty_runs"));

        JsonNode oversNode = innNode.path("overs");
        if (oversNode.isArray()) {
            for (JsonNode overNode : oversNode) {
                JsonNode deliveries = overNode.path("deliveries");
                if (!deliveries.isArray()) {
                    continue;
                }
                for (JsonNode del : deliveries) {
                    totalDeliveries++;
                    JsonNode runsNode = del.path("runs");
                    if (runsNode.isObject()) {
                        int delTotal = runsNode.has("total")
                                ? runsNode.path("total").asInt(0)
                                : runsNode.path("batter").asInt(0) + runsNode.path("extras").asInt(0);
                        runs += delTotal;
                        if (runsNode.path("non_boundary").asBoolean(false)) {
                            hasNonBoundaryRuns = true;
                            nonBoundaryCount++;
                        }
                    }
                    JsonNode extrasNode = del.path("extras");
                    boolean isWideOrNoBall = extrasNode.isObject()
                            && (extrasNode.path("wides").asInt(0) > 0 || extrasNode.path("noballs").asInt(0) > 0);
                    if (!isWideOrNoBall) {
                        legalBalls++;
                    }
                    JsonNode wicketsNode = del.path("wickets");
                    if (wicketsNode.isArray()) {
                        for (JsonNode w : wicketsNode) {
                            allDismissals++;
                            String kind = w.path("kind").asText("").trim().toLowerCase(Locale.ROOT);
                            if (!"retired hurt".equals(kind) && !"retired not out".equals(kind)) {
                                teamWickets++;
                            }
                        }
                    }
                    if (hasNonEmptyNode(del.path("replacements"))) {
                        hasReplacements = true;
                        JsonNode repNode = del.path("replacements");
                        if (repNode.isObject()) {
                            var repFields = repNode.fields();
                            while (repFields.hasNext()) {
                                JsonNode val = repFields.next().getValue();
                                replacementCount += val.isArray() ? val.size() : 1;
                            }
                        } else if (repNode.isArray()) {
                            replacementCount += repNode.size();
                        } else {
                            replacementCount++;
                        }
                    }
                }
            }
        }
        return new RawInningsSummary(
                inningsNumber,
                isSuperOver,
                superOverRound,
                battingTeam,
                runs,
                teamWickets,
                allDismissals,
                legalBalls,
                totalDeliveries,
                absentHurtCount,
                hasInningsPenaltyRuns,
                hasReplacements,
                hasNonBoundaryRuns,
                replacementCount,
                nonBoundaryCount
        );
    }

    private static List<String> extractMissingFields(JsonNode missingNode) {
        if (!hasNonEmptyNode(missingNode)) {
            return List.of();
        }
        java.util.Set<String> fields = new java.util.TreeSet<>();
        if (missingNode.isObject()) {
            var it = missingNode.fieldNames();
            while (it.hasNext()) {
                String k = trimToNull(it.next());
                if (k != null) {
                    fields.add(k);
                }
            }
        } else if (missingNode.isArray()) {
            for (JsonNode item : missingNode) {
                if (item.isObject()) {
                    var it = item.fieldNames();
                    while (it.hasNext()) {
                        String k = trimToNull(it.next());
                        if (k != null) {
                            fields.add(k);
                        }
                    }
                } else {
                    String txt = trimToNull(item.asText());
                    if (txt != null) {
                        fields.add(txt);
                    }
                }
            }
        } else {
            String txt = trimToNull(missingNode.asText());
            fields.add(txt != null ? txt : "missing");
        }
        return List.copyOf(fields);
    }

    private static final Pattern CRICKET_OVERS_PATTERN = Pattern.compile("^([0-9]+)(?:\\.([0-5]|0+))?$");
    private static final int MAX_REVISED_LEGAL_BALLS = 600;
    public static final java.util.Set<String> APPROVED_OUTCOME_METHODS = java.util.Set.of("D/L", "Awarded");

    public static boolean isApprovedOutcomeMethod(String method) {
        return method != null && APPROVED_OUTCOME_METHODS.contains(method);
    }

    /**
     * Exact non-floating-point cricket overs notation parser -> integer legal balls.
     * Examples: 9.2 -> 56, 9.5 -> 59, 10.0 -> 60, 10 -> 60. Rejects 9.6, negatives,
     * zero, >600 balls, NaN/Infinity, and multi-decimal fractions.
     */
    public static Integer parseTargetOversToLegalBalls(JsonNode oversNode) {
        if (oversNode == null || oversNode.isMissingNode() || oversNode.isNull()) {
            return null;
        }
        String raw;
        if (oversNode.isNumber()) {
            if (!oversNode.isIntegralNumber() && !oversNode.isBigDecimal() && !oversNode.isDouble() && !oversNode.isFloat() && !oversNode.isBigInteger()) {
                throw new IllegalArgumentException("Unsupported numeric target.overs node: " + oversNode.asText());
            }
            java.math.BigDecimal bd = oversNode.decimalValue();
            raw = bd.toPlainString();
        } else {
            raw = trimToNull(oversNode.asText());
            if (raw == null) {
                return null;
            }
        }
        if (raw.startsWith("+") || raw.startsWith("-")) {
            throw new IllegalArgumentException("Invalid cricket overs notation (signed value): " + raw);
        }
        var m = CRICKET_OVERS_PATTERN.matcher(raw);
        if (!m.matches()) {
            throw new IllegalArgumentException("Invalid cricket overs notation (ball digit must be 0..5): " + raw);
        }
        long overs = Long.parseLong(m.group(1));
        String frac = m.group(2);
        int balls = 0;
        if (frac != null && !frac.isEmpty()) {
            if (frac.chars().allMatch(ch -> ch == '0')) {
                balls = 0;
            } else if (frac.length() == 1) {
                balls = Integer.parseInt(frac);
            } else {
                throw new IllegalArgumentException("Invalid cricket overs notation: " + raw);
            }
        }
        long totalBalls = overs * 6L + balls;
        if (totalBalls < 1L || totalBalls > MAX_REVISED_LEGAL_BALLS) {
            throw new IllegalArgumentException("Revised legal balls out of supported range [1..600]: " + totalBalls + " (from " + raw + ")");
        }
        return (int) totalBalls;
    }

    private static Double parseTargetOvers(JsonNode oversNode) {
        Integer legalBalls = parseTargetOversToLegalBalls(oversNode);
        if (legalBalls == null) {
            return null;
        }
        // Exact cricket decimal representation (e.g. 56 -> "9.2") built from integer arithmetic only.
        int overs = legalBalls / 6;
        int balls = legalBalls % 6;
        return balls == 0 ? (double) overs : Double.valueOf(overs + "." + balls);
    }

    private static boolean hasPositivePenaltyRuns(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return false;
        }
        if (node.isNumber()) {
            return node.asInt(0) > 0;
        }
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var e = fields.next();
                if (e.getValue().isNumber() && e.getValue().asInt(0) > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasNonEmptyNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return false;
        }
        if (node.isArray() || node.isObject()) {
            return !node.isEmpty();
        }
        return !node.asText("").isBlank();
    }

    private MatchFormat resolveCricsheetFormat(String rawMatchType) {
        return switch (rawMatchType) {
            case "T20", "IT20" -> MatchFormat.T20;
            case "ODI", "ODM" -> MatchFormat.ODI;
            case "TEST", "MDM" -> MatchFormat.TEST;
            default -> throw new UnsupportedCricketRuleException(
                    "Unsupported match_type in Cricsheet JSON: " + rawMatchType + " (supported: T20, IT20, ODI, ODM, Test, MDM)");
        };
    }

    private Map<String, List<String>> parsePlayersByTeam(JsonNode playersNode) {
        if (!playersNode.isObject()) {
            return Map.of();
        }
        Map<String, List<String>> map = new LinkedHashMap<>();
        var fields = playersNode.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            List<String> list = new ArrayList<>();
            if (entry.getValue().isArray()) {
                for (JsonNode p : entry.getValue()) {
                    String name = p.asText("").trim();
                    if (!name.isBlank()) list.add(name);
                }
            }
            map.put(entry.getKey().trim(), List.copyOf(list));
        }
        return Collections.unmodifiableMap(map);
    }

    private Map<String, String> parseRegistryPeople(JsonNode peopleNode) {
        if (!peopleNode.isObject()) {
            return Map.of();
        }
        Map<String, String> map = new LinkedHashMap<>();
        var fields = peopleNode.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            String name = entry.getKey().trim();
            String id = entry.getValue().asText("").trim();
            if (!name.isBlank() && !id.isBlank()) {
                map.put(name, id);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    private OutcomeInfo parseOutcome(JsonNode outcomeNode) {
        if (!outcomeNode.isObject() || outcomeNode.isEmpty()) {
            return new OutcomeInfo(MatchOutcomeType.IN_PROGRESS, null, null, null, null, null, null, null, null);
        }
        String winner = outcomeNode.hasNonNull("winner") ? trimToNull(outcomeNode.get("winner").asText()) : null;
        String result = outcomeNode.hasNonNull("result") ? lowerTrimToNull(outcomeNode.get("result").asText()) : null;
        String method = outcomeNode.hasNonNull("method") ? trimToNull(outcomeNode.get("method").asText()) : null;
        String eliminator = outcomeNode.hasNonNull("eliminator") ? trimToNull(outcomeNode.get("eliminator").asText()) : null;
        String bowlOut = outcomeNode.hasNonNull("bowl_out") ? trimToNull(outcomeNode.get("bowl_out").asText()) : null;
        if (eliminator != null && bowlOut != null && !eliminator.equalsIgnoreCase(bowlOut)) {
            throw new IllegalArgumentException(
                    "Conflicting outcome.eliminator ('" + eliminator + "') and outcome.bowl_out ('" + bowlOut + "') winners"
            );
        }
        String tieBreakerWinner = eliminator != null ? eliminator : bowlOut;
        String tieBreakerMethod = eliminator != null ? "ELIMINATOR" : (bowlOut != null ? "BOWL_OUT" : null);

        JsonNode by = outcomeNode.path("by");
        Integer byRuns = by.isObject() && by.has("runs") && by.get("runs").isInt() ? by.get("runs").asInt() : null;
        Integer byWickets = by.isObject() && by.has("wickets") && by.get("wickets").isInt() ? by.get("wickets").asInt() : null;
        Integer byInnings = by.isObject() && by.has("innings") && by.get("innings").isInt() ? by.get("innings").asInt() : null;

        if ("draw".equals(result)) {
            return new OutcomeInfo(MatchOutcomeType.DRAW, null, "Match drawn", method, null, null, byRuns, byWickets, byInnings);
        }
        if ("tie".equals(result) || (result == null && tieBreakerWinner != null)) {
            // Normalize legacy winner+eliminator/bowl_out inputs consistently as TIE with tiebreaker winner
            String resolvedTieWinner = tieBreakerWinner != null ? tieBreakerWinner : winner;
            String summary = resolvedTieWinner != null
                    ? "Match tied (" + resolvedTieWinner + " won tiebreaker)"
                    : "Match tied";
            return new OutcomeInfo(MatchOutcomeType.TIE, null, summary, method, resolvedTieWinner, tieBreakerMethod, byRuns, byWickets, byInnings);
        }
        if ("no result".equals(result)) {
            return new OutcomeInfo(MatchOutcomeType.NO_RESULT, null, "No result", method, null, null, null, null, null);
        }
        if (winner != null) {
            StringBuilder sb = new StringBuilder(winner).append(" won");
            if (byInnings != null && byRuns != null) {
                sb.append(" by an innings and ").append(byRuns).append(byRuns == 1 ? " run" : " runs");
            } else if (byRuns != null) {
                sb.append(" by ").append(byRuns).append(byRuns == 1 ? " run" : " runs");
            } else if (byWickets != null) {
                sb.append(" by ").append(byWickets).append(byWickets == 1 ? " wicket" : " wickets");
            }
            if (method != null) {
                sb.append(" (").append(method).append(")");
            }
            return new OutcomeInfo(MatchOutcomeType.WIN, winner, sb.toString(), method, null, null, byRuns, byWickets, byInnings);
        }
        return new OutcomeInfo(MatchOutcomeType.IN_PROGRESS, null, null, method, null, null, byRuns, byWickets, byInnings);
    }

    private ExtrasBreakdown resolveExtrasBreakdown(JsonNode extrasNode, int extrasTotal) {
        if (extrasNode.isMissingNode() || !extrasNode.isObject() || extrasNode.isEmpty()) {
            if (extrasTotal == 0) {
                return new ExtrasBreakdown(ExtraType.NONE, 0, 0, 0, 0, 0);
            }
            throw new UnsupportedCricketRuleException("Extras total > 0 without extras breakdown");
        }

        int wides = 0;
        int noballs = 0;
        int byes = 0;
        int legbyes = 0;
        int penalty = 0;

        var fields = extrasNode.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            String key = entry.getKey();
            int val = entry.getValue().asInt(-1);
            if (val < 0) {
                throw new IllegalArgumentException("Invalid negative extra count for '" + key + "'");
            }
            switch (key) {
                case "wides" -> wides += val;
                case "noballs" -> noballs += val;
                case "byes" -> byes += val;
                case "legbyes" -> legbyes += val;
                case "penalty" -> penalty += val;
                default -> throw new UnsupportedCricketRuleException("Unsupported extras type in Cricsheet delivery: " + key);
            }
        }

        int breakdownSum = wides + noballs + byes + legbyes + penalty;
        if (breakdownSum != extrasTotal) {
            throw new IllegalArgumentException(
                    "Cricsheet extras breakdown sum (" + breakdownSum + ") does not equal runs.extras (" + extrasTotal + ")");
        }
        if (wides > 0 && (noballs > 0 || byes > 0 || legbyes > 0)) {
            throw new UnsupportedCricketRuleException("Wides cannot be combined with noballs, byes, or legbyes");
        }
        if (byes > 0 && legbyes > 0) {
            throw new UnsupportedCricketRuleException("Simultaneous byes and legbyes are not supported");
        }

        ExtraType primary;
        if (wides > 0) primary = ExtraType.WIDE;
        else if (noballs > 0) primary = ExtraType.NO_BALL;
        else if (byes > 0) primary = ExtraType.BYE;
        else if (legbyes > 0) primary = ExtraType.LEG_BYE;
        else if (penalty > 0) primary = ExtraType.PENALTY;
        else throw new UnsupportedCricketRuleException("Unsupported extras type in Cricsheet delivery");

        return new ExtrasBreakdown(primary, wides, noballs, byes, legbyes, penalty);
    }

    private String extractFielderNames(JsonNode fieldersNode) {
        if (!fieldersNode.isArray() || fieldersNode.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (JsonNode f : fieldersNode) {
            String name = f.isObject() ? f.path("name").asText("").trim() : f.asText("").trim();
            if (!name.isBlank()) {
                names.add(name);
            }
        }
        return names.isEmpty() ? null : String.join(", ", names);
    }

    private String inferNextBatter(
            List<RawDelivery> rawDeliveries,
            int currentIdx,
            String batter,
            String nonStriker,
            String dismissedBatter
    ) {
        if (currentIdx + 1 >= rawDeliveries.size()) {
            return null;
        }
        JsonNode nextDel = rawDeliveries.get(currentIdx + 1).node();
        String nextStriker = nextDel.path("batter").asText("");
        String nextNonStriker = nextDel.path("non_striker").asText("");
        String survivor = dismissedBatter.equals(batter) ? nonStriker : batter;
        if (!nextStriker.isBlank() && !nextStriker.equals(survivor)) {
            return nextStriker;
        }
        if (!nextNonStriker.isBlank() && !nextNonStriker.equals(survivor)) {
            return nextNonStriker;
        }
        return null;
    }

    private static String requiredText(JsonNode node, String field) {
        String value = node.path(field).asText("");
        if (value.isBlank()) {
            throw new IllegalArgumentException("Cricsheet delivery missing '" + field + "'");
        }
        return value.trim();
    }

    private record RawDelivery(int overNumber, JsonNode node) {
    }

    private record ExtrasBreakdown(ExtraType primaryType, int wides, int noballs, int byes, int legbyes, int penalty) {
    }

    private record OutcomeInfo(
            MatchOutcomeType outcomeType,
            String winnerTeam,
            String resultSummary,
            String method,
            String tieBreakerWinner,
            String tieBreakerMethod,
            Integer byRuns,
            Integer byWickets,
            Integer byInnings
    ) {
    }

    public record CanonicalMatchIdentity(String externalMatchId, String cricsheetMatchId, String numericPrefixCandidate) {
        public CanonicalMatchIdentity(String externalMatchId, String cricsheetMatchId) {
            this(externalMatchId, cricsheetMatchId, cricsheetMatchId);
        }
    }

    public record CricsheetMetadata(
            String dataVersion,
            String createdDate,
            Integer revision,
            String matchTypeRaw,
            String teamType,
            String gender,
            String city,
            Integer ballsPerOver,
            String outcomeMethod,
            String tieBreakerWinner,
            Integer outcomeByRuns,
            Integer outcomeByWickets,
            Integer outcomeByInnings,
            boolean missingDataFlagged,
            boolean invalidDateFlagged,
            List<String> missingFields,
            String tieBreakerMethod
    ) {
        public CricsheetMetadata(
                String dataVersion,
                String createdDate,
                Integer revision,
                String matchTypeRaw,
                String teamType,
                String gender,
                String city,
                Integer ballsPerOver,
                String outcomeMethod,
                String tieBreakerWinner,
                Integer outcomeByRuns,
                Integer outcomeByWickets,
                Integer outcomeByInnings,
                boolean missingDataFlagged
        ) {
            this(dataVersion, createdDate, revision, matchTypeRaw, teamType, gender, city, ballsPerOver,
                    outcomeMethod, tieBreakerWinner, outcomeByRuns, outcomeByWickets, outcomeByInnings,
                    missingDataFlagged, false, List.of(), null);
        }

        public CricsheetMetadata {
            missingFields = missingFields != null ? List.copyOf(missingFields) : List.of();
        }
    }

    public record RawInningsSummary(
            int inningsNumber,
            boolean isSuperOver,
            int superOverRound,
            String battingTeam,
            int runs,
            int teamWickets,
            int allDismissals,
            int legalBalls,
            int totalDeliveries,
            int absentHurtCount,
            boolean hasInningsPenaltyRuns,
            boolean hasReplacements,
            boolean hasNonBoundaryRuns,
            int replacementCount,
            int nonBoundaryCount
    ) {
        public RawInningsSummary(
                int inningsNumber,
                boolean isSuperOver,
                int superOverRound,
                String battingTeam,
                int runs,
                int teamWickets,
                int allDismissals,
                int legalBalls,
                int totalDeliveries,
                int absentHurtCount,
                boolean hasInningsPenaltyRuns,
                boolean hasReplacements,
                boolean hasNonBoundaryRuns
        ) {
            this(inningsNumber, isSuperOver, superOverRound, battingTeam, runs, teamWickets, allDismissals,
                    legalBalls, totalDeliveries, absentHurtCount, hasInningsPenaltyRuns, hasReplacements,
                    hasNonBoundaryRuns, hasReplacements ? 1 : 0, hasNonBoundaryRuns ? 1 : 0);
        }
    }

    private static Double legalBallsToDisplayOvers(Integer legalBalls) {
        if (legalBalls == null) {
            return null;
        }
        int overs = legalBalls / 6;
        int balls = legalBalls % 6;
        return balls == 0 ? (double) overs : Double.valueOf(overs + "." + balls);
    }

    public record ParsedInningsMeta(
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            boolean declared,
            boolean forfeited,
            boolean followOn,
            Integer targetRuns,
            boolean isSuperOver,
            int superOverRound,
            Double targetOvers,
            Integer revisedMaxLegalBalls
    ) {
        public ParsedInningsMeta(
                int inningsNumber,
                String battingTeam,
                String bowlingTeam,
                boolean declared,
                boolean forfeited,
                boolean followOn,
                Integer targetRuns,
                boolean isSuperOver,
                int superOverRound,
                Double targetOvers
        ) {
            this(inningsNumber, battingTeam, bowlingTeam, declared, forfeited, followOn,
                    targetRuns, isSuperOver, superOverRound, targetOvers, null);
        }

        public ParsedInningsMeta(
                int inningsNumber,
                String battingTeam,
                String bowlingTeam,
                boolean declared,
                boolean forfeited,
                boolean followOn,
                Integer targetRuns
        ) {
            this(inningsNumber, battingTeam, bowlingTeam, declared, forfeited, followOn, targetRuns, false, 0, null, null);
        }

        public ParsedInningsMeta(
                int inningsNumber,
                String battingTeam,
                String bowlingTeam,
                boolean declared,
                boolean forfeited,
                boolean followOn,
                Integer targetRuns,
                boolean isSuperOver,
                int superOverRound
        ) {
            this(inningsNumber, battingTeam, bowlingTeam, declared, forfeited, followOn, targetRuns, isSuperOver, superOverRound, null);
        }
    }

    public record ParsedSuperOverEvent(int superOverRound, BallEvent event) {
    }

    public record DeliveryKey(int inningsNumber, boolean isSuperOver, int superOverRound, int eventSequence) {
    }

    public record ParsedReplacement(
            int inningsNumber,
            boolean isSuperOver,
            int superOverRound,
            int eventSequence,
            int replacementIndex,
            String scope,
            String reason,
            String roleName,
            String teamName,
            String playerInName,
            String playerOutName
    ) {
    }

    private static boolean parseNonBoundaryFlag(JsonNode runsNode) {
        if (runsNode == null || !runsNode.has("non_boundary") || runsNode.get("non_boundary").isNull()) {
            return false;
        }
        JsonNode nb = runsNode.get("non_boundary");
        if (!nb.isBoolean()) {
            throw new IllegalArgumentException("Cricsheet delivery runs.non_boundary must be a boolean");
        }
        return nb.booleanValue();
    }

    private static List<ParsedReplacement> parseDeliveryReplacements(
            JsonNode replacementsNode,
            int inningsNumber,
            boolean isSuperOver,
            int superOverRound,
            int eventSequence,
            String teamA,
            String teamB
    ) {
        if (replacementsNode == null || replacementsNode.isMissingNode() || replacementsNode.isNull()) {
            return List.of();
        }
        if (!replacementsNode.isObject()) {
            throw new IllegalArgumentException("Cricsheet delivery 'replacements' must be an object");
        }
        if (replacementsNode.isEmpty()) {
            return List.of();
        }
        TreeMap<String, JsonNode> sortedScopes = new TreeMap<>();
        var it = replacementsNode.fields();
        while (it.hasNext()) {
            var e = it.next();
            String normScope = e.getKey() != null ? e.getKey().trim().toLowerCase(Locale.ROOT) : "";
            if (!"match".equals(normScope) && !"role".equals(normScope)) {
                throw new IllegalArgumentException("Unsupported Cricsheet replacement scope: " + e.getKey());
            }
            if (sortedScopes.put(normScope, e.getValue()) != null) {
                throw new IllegalArgumentException("Duplicate Cricsheet replacement scope key: " + e.getKey());
            }
        }
        List<ParsedReplacement> parsed = new ArrayList<>();
        int idx = 0;
        for (Map.Entry<String, JsonNode> scopeEntry : sortedScopes.entrySet()) {
            String scopeUpper = "role".equals(scopeEntry.getKey()) ? "ROLE" : "MATCH";
            JsonNode arr = scopeEntry.getValue();
            if (!arr.isArray()) {
                throw new IllegalArgumentException("Cricsheet replacements." + scopeEntry.getKey() + " must be an array");
            }
            for (JsonNode item : arr) {
                if (!item.isObject()) {
                    throw new IllegalArgumentException("Cricsheet replacement entry must be an object");
                }
                String playerIn = item.hasNonNull("in") ? trimToNull(item.get("in").asText()) : null;
                if (playerIn == null) {
                    throw new IllegalArgumentException("Cricsheet replacement entry missing required 'in' player");
                }
                if (playerIn.length() > 120) {
                    throw new IllegalArgumentException("Cricsheet replacement 'in' player name exceeds 120 characters");
                }
                String playerOut = item.hasNonNull("out") ? trimToNull(item.get("out").asText()) : null;
                if (playerOut != null && playerOut.length() > 120) {
                    throw new IllegalArgumentException("Cricsheet replacement 'out' player name exceeds 120 characters");
                }
                String reason = item.hasNonNull("reason") ? lowerTrimToNull(item.get("reason").asText()) : null;
                if (reason == null) {
                    throw new IllegalArgumentException("Cricsheet replacement entry missing required 'reason'");
                }
                if (reason.length() > 80) {
                    throw new IllegalArgumentException("Cricsheet replacement 'reason' exceeds 80 characters");
                }
                String roleName = null;
                if ("ROLE".equals(scopeUpper)) {
                    roleName = item.hasNonNull("role") ? lowerTrimToNull(item.get("role").asText()) : null;
                    if (roleName == null) {
                        throw new IllegalArgumentException("Cricsheet ROLE replacement missing required 'role'");
                    }
                    if (roleName.length() > 32) {
                        throw new IllegalArgumentException("Cricsheet replacement 'role' exceeds 32 characters");
                    }
                } else if (item.hasNonNull("role") && trimToNull(item.get("role").asText()) != null) {
                    throw new IllegalArgumentException("Cricsheet MATCH replacement must not specify 'role'");
                }
                String teamName = item.hasNonNull("team") ? trimToNull(item.get("team").asText()) : null;
                if (teamName != null) {
                    if (teamName.length() > 120) {
                        throw new IllegalArgumentException("Cricsheet replacement 'team' exceeds 120 characters");
                    }
                    if (!teamName.equalsIgnoreCase(teamA) && !teamName.equalsIgnoreCase(teamB)) {
                        throw new IllegalArgumentException("Cricsheet replacement 'team' '" + teamName + "' not in info.teams");
                    }
                }
                parsed.add(new ParsedReplacement(
                        inningsNumber, isSuperOver, superOverRound, eventSequence, idx++,
                        scopeUpper, reason, roleName, teamName, playerIn, playerOut
                ));
            }
        }
        return parsed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String lowerTrimToNull(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null ? trimmed.toLowerCase(Locale.ROOT) : null;
    }

    public record ParsedCricsheetMatch(
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            Integer oversPerInnings,
            MatchFormat format,
            String competition,
            String season,
            String matchNumber,
            Integer daysScheduled,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            String resultSummary,
            Map<String, List<String>> playersByTeam,
            Map<String, String> registryPeople,
            List<ParsedInningsMeta> inningsMetadata,
            String payloadSha256,
            List<BallEvent> events,
            List<ParsedInningsMeta> superOverInningsMetadata,
            List<BallEvent> superOverEvents,
            List<ParsedSuperOverEvent> superOverDeliveries,
            String tossWinnerTeam,
            String tossDecision,
            String playerOfMatch,
            CricsheetMetadata metadata,
            Map<Integer, RawInningsSummary> rawInningsSummaries,
            Map<Integer, RawInningsSummary> rawSuperOverSummaries,
            List<ParsedReplacement> replacements,
            java.util.Set<DeliveryKey> nonBoundaryDeliveries
    ) {
        public ParsedCricsheetMatch {
            replacements = replacements != null ? List.copyOf(replacements) : List.of();
            nonBoundaryDeliveries = nonBoundaryDeliveries != null
                    ? Collections.unmodifiableSet(new java.util.LinkedHashSet<>(nonBoundaryDeliveries))
                    : java.util.Set.of();
        }

        public boolean isNonBoundary(int inningsNumber, boolean isSuperOver, int superOverRound, int eventSequence) {
            return nonBoundaryDeliveries.contains(new DeliveryKey(inningsNumber, isSuperOver, superOverRound, eventSequence));
        }

        public ParsedCricsheetMatch(
                String teamA,
                String teamB,
                String battingFirstTeam,
                String venue,
                LocalDate matchDate,
                Integer oversPerInnings,
                MatchFormat format,
                String competition,
                String season,
                String matchNumber,
                Integer daysScheduled,
                MatchOutcomeType outcomeType,
                String winnerTeam,
                String resultSummary,
                Map<String, List<String>> playersByTeam,
                Map<String, String> registryPeople,
                List<ParsedInningsMeta> inningsMetadata,
                String payloadSha256,
                List<BallEvent> events,
                List<ParsedInningsMeta> superOverInningsMetadata,
                List<BallEvent> superOverEvents,
                List<ParsedSuperOverEvent> superOverDeliveries,
                String tossWinnerTeam,
                String tossDecision,
                String playerOfMatch,
                CricsheetMetadata metadata,
                Map<Integer, RawInningsSummary> rawInningsSummaries,
                Map<Integer, RawInningsSummary> rawSuperOverSummaries
        ) {
            this(teamA, teamB, battingFirstTeam, venue, matchDate, oversPerInnings, format, competition, season,
                    matchNumber, daysScheduled, outcomeType, winnerTeam, resultSummary, playersByTeam,
                    registryPeople, inningsMetadata, payloadSha256, events,
                    superOverInningsMetadata, superOverEvents, superOverDeliveries,
                    tossWinnerTeam, tossDecision, playerOfMatch, metadata,
                    rawInningsSummaries, rawSuperOverSummaries, List.of(), java.util.Set.of());
        }

        public ParsedCricsheetMatch(
                String teamA,
                String teamB,
                String battingFirstTeam,
                String venue,
                LocalDate matchDate,
                Integer oversPerInnings,
                MatchFormat format,
                String competition,
                String season,
                String matchNumber,
                Integer daysScheduled,
                MatchOutcomeType outcomeType,
                String winnerTeam,
                String resultSummary,
                Map<String, List<String>> playersByTeam,
                Map<String, String> registryPeople,
                List<ParsedInningsMeta> inningsMetadata,
                String payloadSha256,
                List<BallEvent> events
        ) {
            this(teamA, teamB, battingFirstTeam, venue, matchDate, oversPerInnings, format, competition, season,
                    matchNumber, daysScheduled, outcomeType, winnerTeam, resultSummary, playersByTeam,
                    registryPeople, inningsMetadata, payloadSha256, events, List.of(), List.of(), List.of(),
                    null, null, null, null, Map.of(), Map.of());
        }

        public ParsedCricsheetMatch(
                String teamA,
                String teamB,
                String battingFirstTeam,
                String venue,
                LocalDate matchDate,
                Integer oversPerInnings,
                MatchFormat format,
                String competition,
                String season,
                String matchNumber,
                Integer daysScheduled,
                MatchOutcomeType outcomeType,
                String winnerTeam,
                String resultSummary,
                Map<String, List<String>> playersByTeam,
                Map<String, String> registryPeople,
                List<ParsedInningsMeta> inningsMetadata,
                String payloadSha256,
                List<BallEvent> events,
                List<ParsedInningsMeta> superOverInningsMetadata,
                List<BallEvent> superOverEvents,
                List<ParsedSuperOverEvent> superOverDeliveries
        ) {
            this(teamA, teamB, battingFirstTeam, venue, matchDate, oversPerInnings, format, competition, season,
                    matchNumber, daysScheduled, outcomeType, winnerTeam, resultSummary, playersByTeam,
                    registryPeople, inningsMetadata, payloadSha256, events,
                    superOverInningsMetadata, superOverEvents, superOverDeliveries,
                    null, null, null, null, Map.of(), Map.of());
        }

        public ParsedCricsheetMatch(
                String teamA,
                String teamB,
                String battingFirstTeam,
                String venue,
                LocalDate matchDate,
                Integer oversPerInnings,
                MatchFormat format,
                String competition,
                String season,
                String matchNumber,
                Integer daysScheduled,
                MatchOutcomeType outcomeType,
                String winnerTeam,
                String resultSummary,
                Map<String, List<String>> playersByTeam,
                Map<String, String> registryPeople,
                List<ParsedInningsMeta> inningsMetadata,
                String payloadSha256,
                List<BallEvent> events,
                List<ParsedInningsMeta> superOverInningsMetadata,
                List<BallEvent> superOverEvents,
                List<ParsedSuperOverEvent> superOverDeliveries,
                String tossWinnerTeam,
                String tossDecision,
                String playerOfMatch
        ) {
            this(teamA, teamB, battingFirstTeam, venue, matchDate, oversPerInnings, format, competition, season,
                    matchNumber, daysScheduled, outcomeType, winnerTeam, resultSummary, playersByTeam,
                    registryPeople, inningsMetadata, payloadSha256, events,
                    superOverInningsMetadata, superOverEvents, superOverDeliveries,
                    tossWinnerTeam, tossDecision, playerOfMatch, null, Map.of(), Map.of());
        }
    }

    private List<ParsedInningsMeta> parseSuperOverMetadata(List<JsonNode> superOverInnings, String teamA, String teamB) {
        List<ParsedInningsMeta> meta = new ArrayList<>();
        String roundFirstTeam = null;
        for (int idx = 0; idx < superOverInnings.size(); idx++) {
            JsonNode innNode = superOverInnings.get(idx);
            int round = (idx / 2) + 1;
            int inningsNum = (idx % 2) + 1;
            String batTeam = innNode.path("team").asText("").trim();
            if (!batTeam.equals(teamA) && !batTeam.equals(teamB)) {
                throw new IllegalArgumentException("Super Over innings team '" + batTeam + "' not in info.teams");
            }
            if (inningsNum == 1) {
                roundFirstTeam = batTeam;
            } else if (batTeam.equals(roundFirstTeam)) {
                throw new IllegalArgumentException("Super Over round " + round + " second innings cannot be batted by the same team '" + batTeam + "'");
            }
            String bowlTeam = batTeam.equals(teamA) ? teamB : teamA;
            Integer target = innNode.path("target").hasNonNull("runs")
                    ? innNode.path("target").path("runs").asInt()
                    : null;
            Double targetOvers = parseTargetOvers(innNode.path("target").path("overs"));
            meta.add(new ParsedInningsMeta(inningsNum, batTeam, bowlTeam, false, false, false, target, true, round, targetOvers));
        }
        return List.copyOf(meta);
    }

    private Map<Integer, RawInningsSummary> parseRawSuperOverSummaries(List<JsonNode> superOverInnings) {
        Map<Integer, RawInningsSummary> map = new LinkedHashMap<>();
        for (int idx = 0; idx < superOverInnings.size(); idx++) {
            JsonNode innNode = superOverInnings.get(idx);
            int round = (idx / 2) + 1;
            int inningsNum = (idx % 2) + 1;
            String batTeam = innNode.path("team").asText("").trim();
            map.put(100 * round + inningsNum, computeRawInningsSummary(innNode, inningsNum, true, round, batTeam));
        }
        return map;
    }

    private List<ParsedSuperOverEvent> parseSuperOverEvents(
            List<JsonNode> superOverInnings,
            UUID matchId,
            Instant baseTimestamp,
            int effectiveBpo,
            String teamA,
            String teamB,
            List<ParsedReplacement> replacementsOut,
            java.util.Set<DeliveryKey> nonBoundaryOut
    ) {
        List<ParsedSuperOverEvent> soEvents = new ArrayList<>();
        int globalOrder = 0;
        for (int idx = 0; idx < superOverInnings.size(); idx++) {
            JsonNode innNode = superOverInnings.get(idx);
            int round = (idx / 2) + 1;
            int inningsNum = (idx % 2) + 1;
            JsonNode oversNode = innNode.path("overs");
            if (!oversNode.isArray()) {
                continue;
            }
            List<RawDelivery> rawDeliveries = new ArrayList<>();
            for (JsonNode overNode : oversNode) {
                if (!overNode.has("over") || !overNode.get("over").isInt()) {
                    throw new IllegalArgumentException("Super Over entry missing integer 'over' field");
                }
                int overNum = overNode.get("over").asInt();
                if (overNum < 0) {
                    throw new IllegalArgumentException("Super Over number cannot be negative: " + overNum);
                }
                JsonNode deliveries = overNode.path("deliveries");
                if (!deliveries.isArray()) {
                    throw new IllegalArgumentException("Super Over " + overNum + " missing 'deliveries' array");
                }
                for (JsonNode del : deliveries) {
                    rawDeliveries.add(new RawDelivery(overNum, del));
                }
            }

            int legalBallsSoFar = 0;
            for (int i = 0; i < rawDeliveries.size(); i++) {
                RawDelivery current = rawDeliveries.get(i);
                JsonNode d = current.node();
                int seq = i + 1;
                globalOrder++;

                String batter = requiredText(d, "batter");
                String nonStriker = requiredText(d, "non_striker");
                String bowler = requiredText(d, "bowler");

                JsonNode runsNode = d.path("runs");
                if (!runsNode.isObject()) {
                    throw new IllegalArgumentException("Super Over delivery missing 'runs' object");
                }
                int batterRuns = runsNode.path("batter").asInt(-1);
                int extrasTotal = runsNode.path("extras").asInt(-1);
                if (batterRuns < 0 || extrasTotal < 0) {
                    throw new IllegalArgumentException("Super Over delivery has invalid negative or missing batter/extras runs");
                }
                if (runsNode.has("total") && runsNode.get("total").asInt(-1) != batterRuns + extrasTotal) {
                    throw new IllegalArgumentException("Super Over delivery runs.total does not equal batter + extras");
                }
                if (parseNonBoundaryFlag(runsNode)) {
                    nonBoundaryOut.add(new DeliveryKey(inningsNum, true, round, seq));
                }
                replacementsOut.addAll(parseDeliveryReplacements(
                        d.path("replacements"), inningsNum, true, round, seq, teamA, teamB
                ));

                ExtrasBreakdown extras = resolveExtrasBreakdown(d.path("extras"), extrasTotal);
                boolean legalDelivery = extras.primaryType().isLegalDelivery();
                int ballNumber = (legalBallsSoFar % effectiveBpo) + 1;
                if (legalDelivery) {
                    legalBallsSoFar++;
                }

                boolean wicket = false;
                DismissalType dismissalType = null;
                String dismissedBatter = null;
                String nextBatter = null;
                String fielderNames = null;
                JsonNode wicketsNode = d.path("wickets");
                if (wicketsNode.isArray() && !wicketsNode.isEmpty()) {
                    if (wicketsNode.size() > 1) {
                        throw new UnsupportedCricketRuleException("Multiple dismissals on a single Super Over delivery are not supported");
                    }
                    wicket = true;
                    JsonNode wNode = wicketsNode.get(0);
                    dismissalType = DismissalType.fromCricsheetKind(wNode.path("kind").asText(""));
                    dismissedBatter = requiredText(wNode, "player_out");
                    nextBatter = inferNextBatter(rawDeliveries, i, batter, nonStriker, dismissedBatter);
                    fielderNames = extractFielderNames(wNode.path("fielders"));
                }

                BallEvent event = new BallEvent(
                        UUID.randomUUID(),
                        "so-" + matchId + "-r" + round + "-inn" + inningsNum + "-seq-" + seq,
                        matchId,
                        inningsNum,
                        seq,
                        current.overNumber(),
                        ballNumber,
                        batter,
                        nonStriker,
                        bowler,
                        batterRuns,
                        extrasTotal,
                        extras.primaryType(),
                        batterRuns + extrasTotal,
                        legalDelivery,
                        wicket,
                        dismissalType,
                        dismissedBatter,
                        nextBatter,
                        baseTimestamp != null ? baseTimestamp.plusSeconds(globalOrder) : null,
                        extras.wides(),
                        extras.noballs(),
                        extras.byes(),
                        extras.legbyes(),
                        extras.penalty(),
                        fielderNames,
                        null, null, null, null
                );
                soEvents.add(new ParsedSuperOverEvent(round, event));
            }
        }
        return List.copyOf(soEvents);
    }
}
