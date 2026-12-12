package com.crickbro.service;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.UUID;

/**
 * Parses Cricsheet JSON (v1.0.0 / v1.1.0) across T20, ODI, and Test formats
 * into sequential BallEvent domain objects and rich match/player metadata.
 */
@Component
public class CricsheetParser {

    private final ObjectMapper objectMapper;

    public CricsheetParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedCricsheetMatch parse(String jsonContent, UUID matchId) {
        JsonNode root;
        try {
            root = objectMapper.readTree(jsonContent);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid Cricsheet JSON payload: malformed JSON syntax", e);
        }

        JsonNode info = root.path("info");
        if (info.isMissingNode() || !info.isObject()) {
            throw new IllegalArgumentException("Cricsheet JSON missing 'info' object");
        }

        String rawMatchType = info.path("match_type").asText("").trim().toUpperCase(Locale.ROOT);
        MatchFormat format = resolveCricsheetFormat(rawMatchType);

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
        JsonNode datesNode = info.path("dates");
        if (datesNode.isArray() && !datesNode.isEmpty()) {
            try {
                matchDate = LocalDate.parse(datesNode.get(0).asText().trim());
            } catch (Exception ignored) {
                matchDate = null;
            }
        }

        Map<String, List<String>> playersByTeam = parsePlayersByTeam(info.path("players"));
        Map<String, String> registryPeople = parseRegistryPeople(info.path("registry").path("people"));
        OutcomeInfo outcome = parseOutcome(info.path("outcome"));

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
        List<BallEvent> events = new ArrayList<>();
        Instant baseTimestamp = matchDate != null
                ? matchDate.atStartOfDay().toInstant(java.time.ZoneOffset.UTC)
                : Instant.now();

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

            inningsMetadata.add(new ParsedInningsMeta(
                    inningsNumber, innBattingTeam, innBowlingTeam, declared, forfeited, followOn, targetRuns));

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

                ExtrasBreakdown extras = resolveExtrasBreakdown(del.path("extras"), extrasTotal);
                boolean legalDelivery = extras.primaryType().isLegalDelivery();
                int ballNumber = (legalBallsSoFar % 6) + 1;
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
                        baseTimestamp.plusSeconds(globalOrder * 30L),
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
        List<ParsedSuperOverEvent> superOverDeliveries = parseSuperOverEvents(superOverInnings, matchId, baseTimestamp);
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
                computeSha256(jsonContent),
                List.copyOf(events),
                superOverMeta,
                superOverEvents,
                superOverDeliveries,
                tossWinnerTeam,
                tossDecision,
                playerOfMatch
        );
    }

    public static String computeSha256(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(content.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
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
            return new OutcomeInfo(MatchOutcomeType.IN_PROGRESS, null, null);
        }
        String winner = outcomeNode.hasNonNull("winner") ? outcomeNode.get("winner").asText().trim() : null;
        String result = outcomeNode.hasNonNull("result") ? outcomeNode.get("result").asText().trim().toLowerCase(Locale.ROOT) : null;
        String method = outcomeNode.hasNonNull("method") ? outcomeNode.get("method").asText().trim() : null;

        if ("draw".equals(result)) {
            return new OutcomeInfo(MatchOutcomeType.DRAW, null, "Match drawn");
        }
        if ("tie".equals(result)) {
            String summary = winner != null ? "Match tied (" + winner + " won tiebreaker)" : "Match tied";
            return new OutcomeInfo(MatchOutcomeType.TIE, winner, summary);
        }
        if ("no result".equals(result)) {
            return new OutcomeInfo(MatchOutcomeType.NO_RESULT, null, "No result");
        }
        if (winner != null && !winner.isBlank()) {
            JsonNode by = outcomeNode.path("by");
            StringBuilder sb = new StringBuilder(winner).append(" won");
            if (by.has("innings") && by.has("runs")) {
                int r = by.path("runs").asInt(0);
                sb.append(" by an innings and ").append(r).append(r == 1 ? " run" : " runs");
            } else if (by.has("runs")) {
                int r = by.path("runs").asInt(0);
                sb.append(" by ").append(r).append(r == 1 ? " run" : " runs");
            } else if (by.has("wickets")) {
                int w = by.path("wickets").asInt(0);
                sb.append(" by ").append(w).append(w == 1 ? " wicket" : " wickets");
            }
            if (method != null && !method.isBlank()) {
                sb.append(" (").append(method).append(")");
            }
            return new OutcomeInfo(MatchOutcomeType.WIN, winner, sb.toString());
        }
        return new OutcomeInfo(MatchOutcomeType.IN_PROGRESS, null, null);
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

    private record OutcomeInfo(MatchOutcomeType outcomeType, String winnerTeam, String resultSummary) {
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
            int superOverRound
    ) {
        public ParsedInningsMeta(
                int inningsNumber,
                String battingTeam,
                String bowlingTeam,
                boolean declared,
                boolean forfeited,
                boolean followOn,
                Integer targetRuns
        ) {
            this(inningsNumber, battingTeam, bowlingTeam, declared, forfeited, followOn, targetRuns, false, 0);
        }
    }

    public record ParsedSuperOverEvent(int superOverRound, BallEvent event) {
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
            String playerOfMatch
    ) {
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
                    null, null, null);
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
                    null, null, null);
        }
    }

    private List<ParsedInningsMeta> parseSuperOverMetadata(List<JsonNode> superOverInnings, String teamA, String teamB) {
        List<ParsedInningsMeta> meta = new ArrayList<>();
        for (int idx = 0; idx < superOverInnings.size(); idx++) {
            JsonNode innNode = superOverInnings.get(idx);
            int round = (idx / 2) + 1;
            int inningsNum = (idx % 2) + 1;
            String batTeam = innNode.path("team").asText("").trim();
            if (!batTeam.equals(teamA) && !batTeam.equals(teamB)) {
                throw new IllegalArgumentException("Super Over innings team '" + batTeam + "' not in info.teams");
            }
            String bowlTeam = batTeam.equals(teamA) ? teamB : teamA;
            Integer target = innNode.path("target").hasNonNull("runs")
                    ? innNode.path("target").path("runs").asInt()
                    : null;
            meta.add(new ParsedInningsMeta(inningsNum, batTeam, bowlTeam, false, false, false, target, true, round));
        }
        return List.copyOf(meta);
    }

    private List<ParsedSuperOverEvent> parseSuperOverEvents(List<JsonNode> superOverInnings, UUID matchId, Instant baseTimestamp) {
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

                ExtrasBreakdown extras = resolveExtrasBreakdown(d.path("extras"), extrasTotal);
                boolean legalDelivery = extras.primaryType().isLegalDelivery();
                int ballNumber = (legalBallsSoFar % 6) + 1;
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
                        baseTimestamp.plusSeconds(globalOrder),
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
