package com.crickbro.service;

import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Parses Cricsheet JSON (v1.0.0 / v1.1.0) T20 match files into sequential BallEvent domain objects.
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
            throw new IllegalArgumentException("Invalid Cricsheet JSON payload: " + e.getMessage(), e);
        }

        JsonNode info = root.path("info");
        if (info.isMissingNode() || !info.isObject()) {
            throw new IllegalArgumentException("Cricsheet JSON missing 'info' object");
        }

        String matchType = info.path("match_type").asText("").trim().toUpperCase(Locale.ROOT);
        if (!matchType.equals("T20") && !matchType.equals("IT20")) {
            throw new UnsupportedCricketRuleException(
                    "Only T20/IT20 Cricsheet matches are supported; found match_type=" + matchType);
        }

        JsonNode teamsNode = info.path("teams");
        if (!teamsNode.isArray() || teamsNode.size() != 2) {
            throw new IllegalArgumentException("Cricsheet 'info.teams' must contain exactly 2 teams");
        }
        String teamA = teamsNode.get(0).asText().trim();
        String teamB = teamsNode.get(1).asText().trim();
        if (teamA.isBlank() || teamB.isBlank() || teamA.equalsIgnoreCase(teamB)) {
            throw new IllegalArgumentException("Cricsheet 'info.teams' must contain two distinct non-empty teams");
        }
        int oversPerInnings = info.path("overs").asInt(20);
        if (oversPerInnings < 1 || oversPerInnings > 50) {
            throw new UnsupportedCricketRuleException("Unsupported info.overs value: " + oversPerInnings);
        }
        String venue = info.hasNonNull("venue") ? info.get("venue").asText().trim() : null;

        LocalDate matchDate = null;
        JsonNode datesNode = info.path("dates");
        if (datesNode.isArray() && !datesNode.isEmpty()) {
            try {
                matchDate = LocalDate.parse(datesNode.get(0).asText().trim());
            } catch (Exception ignored) {
                matchDate = null;
            }
        }

        JsonNode inningsArray = root.path("innings");
        if (!inningsArray.isArray() || inningsArray.isEmpty()) {
            throw new IllegalArgumentException("Cricsheet JSON missing 'innings' array");
        }

        List<JsonNode> regulationInnings = new ArrayList<>();
        for (JsonNode inn : inningsArray) {
            if (inn.path("super_over").asBoolean(false)) {
                continue;
            }
            regulationInnings.add(inn);
        }
        if (regulationInnings.isEmpty() || regulationInnings.size() > 2) {
            throw new UnsupportedCricketRuleException(
                    "Expected 1 or 2 regulation T20 innings, found " + regulationInnings.size());
        }

        String battingFirstTeam = regulationInnings.get(0).path("team").asText().trim();
        if (!battingFirstTeam.equals(teamA) && !battingFirstTeam.equals(teamB)) {
            throw new IllegalArgumentException("First innings batting team '" + battingFirstTeam + "' not in info.teams");
        }
        if (regulationInnings.size() == 2) {
            String secondBattingTeam = regulationInnings.get(1).path("team").asText().trim();
            String expectedSecond = battingFirstTeam.equals(teamA) ? teamB : teamA;
            if (!secondBattingTeam.equals(expectedSecond)) {
                throw new IllegalArgumentException(
                        "Second innings batting team '" + secondBattingTeam + "' does not match expected '" + expectedSecond + "'");
            }
        }

        List<BallEvent> events = new ArrayList<>();
        Instant baseTimestamp = matchDate != null
                ? matchDate.atStartOfDay().toInstant(java.time.ZoneOffset.UTC)
                : Instant.now();

        int globalOrder = 0;
        for (int innIdx = 0; innIdx < regulationInnings.size(); innIdx++) {
            int inningsNumber = innIdx + 1;
            JsonNode innNode = regulationInnings.get(innIdx);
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

                ExtraType extraType = resolveExtraType(del.path("extras"), extrasTotal);
                boolean legalDelivery = extraType.isLegalDelivery();
                int ballNumber = (legalBallsSoFar % 6) + 1;
                if (legalDelivery) {
                    legalBallsSoFar++;
                }

                boolean wicket = false;
                DismissalType dismissalType = null;
                String dismissedBatter = null;
                String nextBatter = null;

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
                        extraType,
                        batterRuns + extrasTotal,
                        legalDelivery,
                        wicket,
                        dismissalType,
                        dismissedBatter,
                        nextBatter,
                        baseTimestamp.plusSeconds(globalOrder * 30L)
                ));
            }
        }

        return new ParsedCricsheetMatch(
                teamA,
                teamB,
                battingFirstTeam,
                venue,
                matchDate,
                oversPerInnings,
                events
        );
    }

    private ExtraType resolveExtraType(JsonNode extrasNode, int extrasTotal) {
        if (extrasNode.isMissingNode() || !extrasNode.isObject() || extrasNode.isEmpty()) {
            return extrasTotal == 0 ? ExtraType.NONE : throwUnsupported("Extras total > 0 without extras breakdown");
        }
        int breakdownSum = 0;
        var fields = extrasNode.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            String key = entry.getKey();
            int val = entry.getValue().asInt(-1);
            if (val < 0) {
                throw new IllegalArgumentException("Invalid negative extra count for '" + key + "'");
            }
            switch (key) {
                case "wides", "noballs", "byes", "legbyes" -> breakdownSum += val;
                case "penalty" -> throw new UnsupportedCricketRuleException("Penalty extras are not supported in Phase 1");
                default -> throw new UnsupportedCricketRuleException("Unsupported extras type in Cricsheet delivery: " + key);
            }
        }
        if (breakdownSum != extrasTotal) {
            throw new IllegalArgumentException(
                    "Cricsheet extras breakdown sum (" + breakdownSum + ") does not equal runs.extras (" + extrasTotal + ")");
        }
        if (extrasNode.has("wides") && (extrasNode.has("noballs") || extrasNode.has("byes") || extrasNode.has("legbyes"))) {
            throw new UnsupportedCricketRuleException("Wides cannot be combined with noballs, byes, or legbyes");
        }
        if (extrasNode.has("byes") && extrasNode.has("legbyes")) {
            throw new UnsupportedCricketRuleException("Simultaneous byes and legbyes are not supported");
        }
        if (extrasNode.has("wides")) {
            return ExtraType.WIDE;
        }
        if (extrasNode.has("noballs")) {
            return ExtraType.NO_BALL;
        }
        if (extrasNode.has("byes")) {
            return ExtraType.BYE;
        }
        if (extrasNode.has("legbyes")) {
            return ExtraType.LEG_BYE;
        }
        throw new UnsupportedCricketRuleException("Unsupported extras type in Cricsheet delivery");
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

    private static <T> T throwUnsupported(String msg) {
        throw new UnsupportedCricketRuleException(msg);
    }

    private record RawDelivery(int overNumber, JsonNode node) {
    }

    public record ParsedCricsheetMatch(
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            int oversPerInnings,
            List<BallEvent> events
    ) {
    }
}
