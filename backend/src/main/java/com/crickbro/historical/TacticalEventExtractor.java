package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.BowlerFigures;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.persistence.HistoricalTacticalEventEntity;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.MatchEntity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class TacticalEventExtractor {

    private final MatchEngine matchEngine;
    private final ObjectMapper objectMapper;

    public TacticalEventExtractor(MatchEngine matchEngine, ObjectMapper objectMapper) {
        this.matchEngine = matchEngine;
        this.objectMapper = objectMapper;
    }

    public List<HistoricalTacticalEventEntity> extractForMatch(
            MatchEntity match,
            List<InningsEntity> inningsMeta,
            List<BallEvent> allEvents
    ) {
        if (allEvents == null || allEvents.isEmpty()) {
            return List.of();
        }
        MatchFormat format = match.getFormat();
        Integer maxOvers = match.getOversPerInnings();
        Integer maxBowlerOvers = format.maxOversPerBowler() != null
                ? format.maxOversPerBowler()
                : (maxOvers != null ? Math.max(1, maxOvers / 5) : null);

        MatchState working = format == MatchFormat.TEST
                ? MatchState.initialTest(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(), match.getDaysScheduled())
                : MatchState.initialLimitedOvers(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(),
                maxOvers != null ? maxOvers : 20, format);

        Map<Integer, InningsEntity> metaByNum = inningsMeta.stream()
                .collect(Collectors.toMap(InningsEntity::getInningsNumber, e -> e, (a, b) -> a));
        Map<Integer, List<BallEvent>> eventsByInn = allEvents.stream()
                .collect(Collectors.groupingBy(BallEvent::inningsNumber));

        // First compute final state cleanly so we have finalResult & chasingWon
        MatchState finalState = working;
        for (int innNum = 1; innNum <= working.maxInningsCount(); innNum++) {
            InningsEntity meta = metaByNum.get(innNum);
            List<BallEvent> innEvents = eventsByInn.getOrDefault(innNum, List.of());
            if (innNum == 2 && !innEvents.isEmpty()
                    && finalState.format() != MatchFormat.TEST
                    && finalState.currentInningsNumber() == 1) {
                finalState = matchEngine.concludeLimitedOversInnings(finalState, meta != null ? meta.getTargetRuns() : null);
            }
            if (innNum == 3 && meta != null && meta.isFollowOn()
                    && finalState.format() == MatchFormat.TEST
                    && finalState.currentInningsNumber() == 3 && !finalState.followOnEnforced()) {
                finalState = matchEngine.enforceFollowOn(finalState);
            }
            for (BallEvent ev : innEvents) {
                if (finalState.status() != MatchStatus.COMPLETED) {
                    finalState = matchEngine.apply(finalState, ev);
                }
            }
            if (meta != null && meta.isDeclared()
                    && finalState.status() != MatchStatus.COMPLETED
                    && finalState.currentInningsNumber() == innNum
                    && finalState.currentInnings().status() != InningsStatus.COMPLETED) {
                finalState = matchEngine.declareInnings(finalState, false);
            }
        }
        if (finalState.status() != MatchStatus.COMPLETED && match.getOutcomeType() == com.crickbro.domain.MatchOutcomeType.DRAW && finalState.format() == MatchFormat.TEST) {
            finalState = matchEngine.concludeAsDraw(finalState, match.getResultSummary());
        }

        Boolean chasingWon = null;
        if (finalState.status() == MatchStatus.COMPLETED) {
            if (format != MatchFormat.TEST && finalState.winnerTeam() != null) {
                chasingWon = finalState.innings2().battingTeam().equals(finalState.winnerTeam());
            } else if (format == MatchFormat.TEST && finalState.innings(4).status() != InningsStatus.NOT_STARTED && finalState.winnerTeam() != null) {
                chasingWon = finalState.innings(4).battingTeam().equals(finalState.winnerTeam());
            }
        }
        String finalResult = finalState.resultSummary() != null
                ? finalState.resultSummary()
                : (match.getResultSummary() != null ? match.getResultSummary() : "Archive in progress");

        List<HistoricalTacticalEventEntity> extracted = new ArrayList<>();
        Instant now = Instant.now();

        working = format == MatchFormat.TEST
                ? MatchState.initialTest(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(), match.getDaysScheduled())
                : MatchState.initialLimitedOvers(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(),
                maxOvers != null ? maxOvers : 20, format);

        for (int innNum = 1; innNum <= working.maxInningsCount(); innNum++) {
            InningsEntity meta = metaByNum.get(innNum);
            List<BallEvent> innEvents = eventsByInn.getOrDefault(innNum, List.of());
            if (innEvents.isEmpty()) {
                continue;
            }
            if (innNum == 2 && working.format() != MatchFormat.TEST && working.currentInningsNumber() == 1) {
                working = matchEngine.concludeLimitedOversInnings(working, meta != null ? meta.getTargetRuns() : null);
            }
            if (innNum == 3 && meta != null && meta.isFollowOn()
                    && working.format() == MatchFormat.TEST
                    && working.currentInningsNumber() == 3 && !working.followOnEnforced()) {
                working = matchEngine.enforceFollowOn(working);
            }

            // Group deliveries by overNumber preserving order
            Map<Integer, List<BallEvent>> oversMap = new LinkedHashMap<>();
            for (BallEvent ev : innEvents) {
                oversMap.computeIfAbsent(ev.overNumber(), k -> new ArrayList<>()).add(ev);
            }
            List<Integer> overNumbers = new ArrayList<>(oversMap.keySet());
            Map<Integer, OverSummary> overSummaries = new LinkedHashMap<>();
            List<OverCapture> captures = new ArrayList<>();

            for (Integer overNum : overNumbers) {
                if (working.status() == MatchStatus.COMPLETED) {
                    break;
                }
                InningsState preInn = working.innings(innNum);
                List<BallEvent> overBalls = oversMap.get(overNum);
                BallEvent firstBall = overBalls.get(0);

                int preRuns = preInn.totalRuns();
                int preWickets = preInn.wickets();
                int preLegalBalls = preInn.legalBalls();
                String bowlerChosen = firstBall.bowler();

                BowlerFigures priorFigs = preInn.bowlers().get(bowlerChosen);
                double bowlerOversPrior = priorFigs != null ? Math.round((priorFigs.legalBalls() / 6.0) * 100.0) / 100.0 : 0.0;
                Double bowlerEcoPrior = (priorFigs != null && priorFigs.legalBalls() > 0)
                        ? Math.round((priorFigs.runsConceded() * 600.0) / priorFigs.legalBalls()) / 100.0
                        : null;

                List<Map<String, Object>> availableBowlers = new ArrayList<>();
                for (BowlerFigures bf : preInn.bowlers().values()) {
                    Integer remOvers = maxBowlerOvers != null ? Math.max(0, maxBowlerOvers - (bf.legalBalls() / 6)) : null;
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("bowler", bf.name());
                    row.put("oversBowled", bf.overs());
                    row.put("economy", bf.legalBalls() > 0 ? Math.round((bf.runsConceded() * 600.0) / bf.legalBalls()) / 100.0 : null);
                    row.put("wickets", bf.wickets());
                    if (remOvers != null) row.put("oversRemaining", remOvers);
                    availableBowlers.add(row);
                }

                for (BallEvent ev : overBalls) {
                    if (working.status() != MatchStatus.COMPLETED) {
                        working = matchEngine.apply(working, ev);
                    }
                }
                InningsState postInn = working.innings(innNum);
                int overRuns = postInn.totalRuns() - preRuns;
                int overWickets = postInn.wickets() - preWickets;

                overSummaries.put(overNum, new OverSummary(overNum, bowlerChosen, overRuns, overWickets));
                captures.add(new OverCapture(
                        overNum, preInn.battingTeam(), preInn.bowlingTeam(),
                        preRuns, preWickets, preLegalBalls, preInn.targetRuns(),
                        bowlerChosen, bowlerOversPrior, bowlerEcoPrior,
                        preInn.bowlers().size(), firstBall.batter(), firstBall.nonStriker(),
                        availableBowlers, overRuns, overWickets
                ));
            }

            for (int idx = 0; idx < captures.size(); idx++) {
                OverCapture c = captures.get(idx);
                Double oversRem = maxOvers != null
                        ? Math.round((Math.max(0, maxOvers * 6 - c.preLegalBalls()) / 6.0) * 100.0) / 100.0
                        : null;
                Integer runsReq = c.targetRuns() != null ? Math.max(0, c.targetRuns() - c.preRuns()) : null;
                Double rrr = (runsReq != null && oversRem != null && oversRem > 0)
                        ? Math.round((runsReq / oversRem) * 100.0) / 100.0
                        : null;

                String matchPhase = classifyPhase(format, c.overNumber(), maxOvers, innNum);

                // Look back up to 2 overs and ahead up to 3 overs
                int prevRuns = 0;
                int prevWkts = 0;
                int prevCount = 0;
                for (int b = Math.max(0, idx - 2); b < idx; b++) {
                    OverSummary os = overSummaries.get(captures.get(b).overNumber());
                    if (os != null) {
                        prevRuns += os.runs();
                        prevWkts += os.wickets();
                        prevCount++;
                    }
                }
                String preWindowSummary = prevCount == 0
                        ? "Opening over of innings"
                        : "Prior " + prevCount + " over(s): " + prevRuns + " runs, " + prevWkts + " wicket(s)";

                int postRuns = 0;
                int postWkts = 0;
                List<Map<String, Object>> subsequent = new ArrayList<>();
                for (int a = idx; a < Math.min(captures.size(), idx + 3); a++) {
                    OverSummary os = overSummaries.get(captures.get(a).overNumber());
                    if (os != null) {
                        postRuns += os.runs();
                        postWkts += os.wickets();
                        Map<String, Object> sMap = new LinkedHashMap<>();
                        sMap.put("overNumber", os.overNumber() + 1);
                        sMap.put("bowler", os.bowler());
                        sMap.put("runs", os.runs());
                        sMap.put("wickets", os.wickets());
                        subsequent.add(sMap);
                    }
                }

                String prevSameEndBowler = idx >= 2 ? captures.get(idx - 2).bowlerChosen() : null;
                boolean newBowlerIntoAttack = prevSameEndBowler != null && !prevSameEndBowler.equals(c.bowlerChosen());
                String category = classifyDecision(
                        format, matchPhase, c, prevRuns, prevWkts, prevCount, newBowlerIntoAttack);

                String evidence = String.format(
                        "In Over %d (%s at %d/%d%s), %s used %s (%.1f overs bowled prior%s). Over yielded %d runs and %d wicket(s); 3-over window %d/%d.",
                        c.overNumber() + 1,
                        c.battingTeam(),
                        c.preRuns(),
                        c.preWickets(),
                        c.targetRuns() != null ? ", target " + c.targetRuns() : "",
                        c.bowlingTeam(),
                        c.bowlerChosen(),
                        c.bowlerOversPrior(),
                        c.bowlerEcoPrior() != null ? ", eco " + c.bowlerEcoPrior() : "",
                        c.overRuns(),
                        c.overWickets(),
                        postRuns,
                        postWkts
                );

                String missingData = "Cricsheet ball-by-ball records what occurred; unbowled squad members' bowling roles, field placements, and captaincy intent are not documented.";
                String confidence = c.availableBowlers().size() >= 3 ? "HIGH" : (c.availableBowlers().size() >= 2 ? "MEDIUM" : "LOW");

                extracted.add(new HistoricalTacticalEventEntity(
                        UUID.randomUUID(),
                        match.getId(),
                        format.name(),
                        match.getCompetition(),
                        match.getSeason(),
                        match.getMatchDate(),
                        innNum,
                        c.overNumber() + 1, // 1-indexed over display
                        c.battingTeam(),
                        c.bowlingTeam(),
                        c.preRuns(),
                        c.preWickets(),
                        c.preLegalBalls(),
                        oversRem,
                        c.targetRuns(),
                        runsReq,
                        rrr,
                        matchPhase,
                        category,
                        c.bowlerChosen(),
                        c.bowlerOversPrior(),
                        c.bowlerEcoPrior(),
                        c.striker(),
                        c.nonStriker(),
                        toJson(c.availableBowlers()),
                        toJson(subsequent),
                        preWindowSummary,
                        c.overRuns(),
                        c.overWickets(),
                        postRuns,
                        postWkts,
                        chasingWon,
                        finalResult,
                        evidence,
                        missingData,
                        confidence,
                        now
                ));
            }

            if (meta != null && meta.isDeclared()
                    && working.status() != MatchStatus.COMPLETED
                    && working.currentInningsNumber() == innNum
                    && working.currentInnings().status() != InningsStatus.COMPLETED) {
                working = matchEngine.declareInnings(working, false);
            }
        }

        return extracted;
    }

    private String classifyPhase(MatchFormat format, int zeroBasedOver, Integer maxOvers, int inningsNumber) {
        int over1 = zeroBasedOver + 1;
        if (format == MatchFormat.TEST) {
            if (inningsNumber == 4) return TacticalConstants.MatchPhase.TEST_FOURTH_INNINGS.name();
            if (over1 <= 15) return TacticalConstants.MatchPhase.NEW_BALL.name();
            if (over1 >= 80 && over1 % 80 <= 15) return TacticalConstants.MatchPhase.SECOND_NEW_BALL.name();
            return TacticalConstants.MatchPhase.MIDDLE_OVERS.name();
        }
        if (format == MatchFormat.ODI) {
            int max = maxOvers != null ? maxOvers : 50;
            if (over1 <= Math.min(10, Math.max(1, max / 5))) return TacticalConstants.MatchPhase.POWERPLAY.name();
            if (over1 > max - 10) return TacticalConstants.MatchPhase.DEATH.name();
            return TacticalConstants.MatchPhase.MIDDLE.name();
        }
        int max = maxOvers != null ? maxOvers : 20;
        int ppEnd = Math.max(1, (int) Math.round(max * 0.3));
        int deathStart = Math.max(ppEnd + 1, max - 4);
        if (over1 <= ppEnd) return TacticalConstants.MatchPhase.POWERPLAY.name();
        if (over1 >= deathStart) return TacticalConstants.MatchPhase.DEATH.name();
        return TacticalConstants.MatchPhase.MIDDLE.name();
    }

    private String classifyDecision(
            MatchFormat format,
            String matchPhase,
            OverCapture c,
            int prevRuns,
            int prevWkts,
            int prevCount,
            boolean newBowlerIntoAttack
    ) {
        if (TacticalConstants.MatchPhase.DEATH.name().equals(matchPhase)
                && c.bowlerOversPrior() >= 1.0
                && (c.bowlerEcoPrior() == null || c.bowlerEcoPrior() <= 8.5)) {
            return TacticalConstants.DecisionCategory.DEATH_BOWLER_DEPLOYED.name();
        }
        if (c.priorBowlersCount() >= 5 && c.bowlerOversPrior() == 0.0) {
            return TacticalConstants.DecisionCategory.PART_TIME_OR_DEPTH_BOWLER.name();
        }
        if (format != MatchFormat.TEST && prevCount > 0 && prevWkts >= 1 && c.overRuns() <= 5) {
            return TacticalConstants.DecisionCategory.WICKET_PRESERVATION_CONSOLIDATION.name();
        }
        if ((format == MatchFormat.T20 && c.overRuns() >= 12) || (format == MatchFormat.ODI && c.overRuns() >= 9)) {
            return TacticalConstants.DecisionCategory.BATTING_ACCELERATION.name();
        }
        if (newBowlerIntoAttack) {
            return TacticalConstants.DecisionCategory.BOWLER_ROTATION_CHANGE.name();
        }
        return TacticalConstants.DecisionCategory.SPELL_CONTINUATION.name();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    private record OverSummary(int overNumber, String bowler, int runs, int wickets) {
    }

    private record OverCapture(
            int overNumber,
            String battingTeam,
            String bowlingTeam,
            int preRuns,
            int preWickets,
            int preLegalBalls,
            Integer targetRuns,
            String bowlerChosen,
            double bowlerOversPrior,
            Double bowlerEcoPrior,
            int priorBowlersCount,
            String striker,
            String nonStriker,
            List<Map<String, Object>> availableBowlers,
            int overRuns,
            int overWickets
    ) {
    }
}
