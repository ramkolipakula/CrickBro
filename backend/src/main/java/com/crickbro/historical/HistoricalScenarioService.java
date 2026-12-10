package com.crickbro.historical;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.historical.HistoricalModels.HistoricalScenarioMatch;
import com.crickbro.historical.HistoricalModels.HistoricalScenarioSearchResponse;
import com.crickbro.historical.HistoricalModels.ScenarioQueryRequest;
import com.crickbro.intelligence.BowlingQuotaCalculator;
import com.crickbro.intelligence.IntelligenceModels.ConfidenceLevel;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.service.MatchService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Feature-based nearest-neighbor scenario matcher over persisted Cricsheet/replay
 * and completed local matches in PostgreSQL.
 */
@Service
public class HistoricalScenarioService {

    private static final double MIN_SIMILARITY_THRESHOLD = 35.0;
    private static final int MAX_CANDIDATE_MATCHES = 200;

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallEventRepository ballEventRepository;
    private final MatchEngine matchEngine;
    private final MatchService matchService;
    private final CricketDataCacheService cricketDataCacheService;
    private final BowlingQuotaCalculator quotaCalculator;

    public HistoricalScenarioService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchEngine matchEngine,
            MatchService matchService,
            CricketDataCacheService cricketDataCacheService,
            BowlingQuotaCalculator quotaCalculator
    ) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.matchEngine = matchEngine;
        this.matchService = matchService;
        this.cricketDataCacheService = cricketDataCacheService;
        this.quotaCalculator = quotaCalculator;
    }

    @Transactional(readOnly = true)
    public HistoricalScenarioSearchResponse findSimilarForLiveMatch(String providerMatchId) {
        NormalizedMatchCentre centre = cricketDataCacheService.getMatchCentre(providerMatchId, false);
        MatchSituation situation = quotaCalculator.fromMatchCentre(centre);
        return searchFromSituation(situation);
    }

    @Transactional(readOnly = true)
    public HistoricalScenarioSearchResponse findSimilarForLocalMatch(UUID matchId) {
        MatchState state = matchService.reconstructState(matchId);
        MatchSituation situation = quotaCalculator.fromLocalMatchState(state);
        return searchFromSituation(situation);
    }

    @Transactional(readOnly = true)
    public HistoricalScenarioSearchResponse searchFromSituation(MatchSituation situation) {
        int remainingBalls = situation.maxOvers() != null
                ? Math.max(0, situation.maxOvers() * 6 - situation.legalBalls())
                : Math.max(0, 90 * 6 - situation.legalBalls());
        double oversRem = Math.round((remainingBalls / 6.0) * 100.0) / 100.0;
        ScenarioQueryRequest query = new ScenarioQueryRequest(
                situation.format(),
                situation.inningsNumber(),
                oversRem,
                situation.runs(),
                situation.target(),
                Math.max(0, 10 - situation.wickets()),
                situation.requiredRunRate(),
                situation.matchId(),
                5
        );
        return search(query);
    }

    @Transactional(readOnly = true)
    public HistoricalScenarioSearchResponse search(ScenarioQueryRequest query) {
        MatchFormat queryFormat = query.format() != null ? query.format() : MatchFormat.T20;
        int limit = query.limit() != null ? query.limit() : 5;

        List<MatchEntity> rawMatches = queryFormat == MatchFormat.OTHER
                ? matchRepository.findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc(
                        PageRequest.of(0, MAX_CANDIDATE_MATCHES)).getContent()
                : matchRepository.findByCanonicalArchiveTrueAndFormatOrderByMatchDateDescCreatedAtDesc(
                        queryFormat, PageRequest.of(0, MAX_CANDIDATE_MATCHES)).getContent();

        List<MatchEntity> candidateMatches = rawMatches.stream()
                .filter(m -> query.excludeMatchId() == null || !query.excludeMatchId().equals(m.getId().toString()))
                .toList();

        Map<UUID, List<BallEvent>> eventsByMatch = Map.of();
        Map<UUID, List<InningsEntity>> inningsByMatch = Map.of();
        if (!candidateMatches.isEmpty()) {
            List<UUID> matchIds = candidateMatches.stream().map(MatchEntity::getId).toList();
            eventsByMatch = ballEventRepository
                    .findByMatchIdInOrderByMatchIdAscInningsNumberAscEventSequenceAsc(matchIds)
                    .stream()
                    .map(BallEventEntity::toDomain)
                    .collect(Collectors.groupingBy(BallEvent::matchId));
            inningsByMatch = inningsRepository
                    .findByMatchIdInOrderByMatchIdAscInningsNumberAsc(matchIds)
                    .stream()
                    .collect(Collectors.groupingBy(InningsEntity::getMatchId));
        }

        List<HistoricalScenarioMatch> bestPerMatch = new ArrayList<>();
        int archivedWithEvents = 0;
        int evaluatedSnapshots = 0;

        for (MatchEntity match : candidateMatches) {
            List<BallEvent> events = eventsByMatch.getOrDefault(match.getId(), List.of());
            if (events.isEmpty()) {
                continue;
            }
            MatchFormat matchFormat = match.getFormat();

            archivedWithEvents++;
            List<InningsEntity> inningsMeta = inningsByMatch.getOrDefault(match.getId(), List.of());
            MatchState finalState = matchService.reconstructStateFromData(match, inningsMeta, events);
            MatchState initial = matchFormat == MatchFormat.TEST
                    ? MatchState.initialTest(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(), match.getDaysScheduled())
                    : MatchState.initialLimitedOvers(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(),
                    match.getOversPerInnings() != null ? match.getOversPerInnings() : 20, matchFormat);

            // Replay all events once to collect intermediate states
            List<MatchState> stateTrace = new ArrayList<>(events.size());
            MatchState working = initial;
            for (BallEvent ev : events) {
                if (ev.inningsNumber() <= working.maxInningsCount() && working.status() != MatchStatus.COMPLETED) {
                    if (ev.inningsNumber() > working.currentInningsNumber()) {
                        if (working.format() == MatchFormat.TEST
                                && working.currentInnings().status() != com.crickbro.domain.InningsStatus.COMPLETED) {
                            working = matchEngine.declareInnings(working, false);
                        } else if (working.format() != MatchFormat.TEST
                                && ev.inningsNumber() == 2
                                && working.currentInningsNumber() == 1) {
                            Integer metaTarget = inningsMeta.stream()
                                    .filter(im -> im.getInningsNumber() == 2)
                                    .map(InningsEntity::getTargetRuns)
                                    .filter(java.util.Objects::nonNull)
                                    .findFirst()
                                    .orElse(null);
                            working = matchEngine.concludeLimitedOversInnings(working, metaTarget);
                        }
                    }
                    working = matchEngine.apply(working, ev);
                }
                stateTrace.add(working);
            }

            int maxOversForSim = match.getOversPerInnings() != null ? match.getOversPerInnings() : 90;
            HistoricalScenarioMatch bestSnapshot = null;
            for (int i = 0; i < events.size(); i++) {
                BallEvent ev = events.get(i);
                if (ev.inningsNumber() != query.inningsNumber() || ev.inningsNumber() > working.maxInningsCount()) {
                    continue;
                }
                MatchState st = stateTrace.get(i);
                InningsState inn = st.innings(ev.inningsNumber());
                boolean isOverBoundary = ev.legalDelivery() && (inn.legalBalls() % 6 == 0);
                boolean isLastInInnings = (i == events.size() - 1) || (events.get(i + 1).inningsNumber() != ev.inningsNumber());
                if (!isOverBoundary && !isLastInInnings) {
                    continue;
                }

                evaluatedSnapshots++;
                double similarity = computeSimilarity(query, st, inn, maxOversForSim);
                if (similarity < MIN_SIMILARITY_THRESHOLD) {
                    continue;
                }

                if (bestSnapshot == null || similarity > bestSnapshot.similarityScore()) {
                    InningsState finalInn = finalState.innings(ev.inningsNumber());
                    int runsAfter = Math.max(0, finalInn.totalRuns() - inn.totalRuns());
                    int wicketsAfter = Math.max(0, finalInn.wickets() - inn.wickets());
                    Boolean chasingWon = null;
                    if (finalState.status() == MatchStatus.COMPLETED) {
                        chasingWon = finalState.innings2().battingTeam().equals(finalState.winnerTeam());
                    }

                    String situationText = inn.totalRuns() + "/" + inn.wickets()
                            + " after " + inn.oversFormatted() + " ov"
                            + (inn.targetRuns() != null
                            ? " (target " + inn.targetRuns() + ", need " + Math.max(0, inn.targetRuns() - inn.totalRuns()) + ")"
                            : "");

                    ConfidenceLevel conf = similarity >= 75.0
                            ? ConfidenceLevel.HIGH
                            : (similarity >= 55.0 ? ConfidenceLevel.MEDIUM : ConfidenceLevel.LOW);

                    bestSnapshot = new HistoricalScenarioMatch(
                            match.getId().toString(),
                            match.getTeamA() + " vs " + match.getTeamB(),
                            match.getVenue() != null ? match.getVenue() : "Recorded Venue",
                            match.getMatchDate() != null ? match.getMatchDate().toString() : "N/A",
                            matchFormat,
                            ev.inningsNumber(),
                            situationText,
                            runsAfter,
                            wicketsAfter,
                            chasingWon,
                            finalState.resultSummary() != null ? finalState.resultSummary() : "In progress / incomplete archive",
                            Math.round(similarity * 10.0) / 10.0,
                            conf,
                            "HISTORICAL_CRICSHEET"
                    );
                }
            }

            if (bestSnapshot != null) {
                bestPerMatch.add(bestSnapshot);
            }
        }

        List<HistoricalScenarioMatch> ranked = bestPerMatch.stream()
                .sorted(Comparator.comparingDouble(HistoricalScenarioMatch::similarityScore).reversed())
                .limit(limit)
                .toList();

        String message;
        if (archivedWithEvents == 0) {
            message = "No historical matches with ball-by-ball events are currently archived in PostgreSQL. Import Cricsheet T20 JSON files on the Replay page to enable historical scenario matching.";
        } else if (ranked.isEmpty()) {
            message = "Evaluated " + archivedWithEvents + " archived match(es) (" + evaluatedSnapshots
                    + " snapshots), but none met the minimum similarity threshold (" + MIN_SIMILARITY_THRESHOLD + "%).";
        } else {
            message = "Found " + ranked.size() + " historically similar scenario(s) across "
                    + archivedWithEvents + " archived match(es).";
        }

        return new HistoricalScenarioSearchResponse(archivedWithEvents, evaluatedSnapshots, message, ranked);
    }

    private double computeSimilarity(
            ScenarioQueryRequest query,
            MatchState st,
            InningsState inn,
            int maxOvers
    ) {
        int maxBalls = Math.max(6, maxOvers * 6);
        int snapBallsRem = Math.max(0, maxBalls - inn.legalBalls());
        double snapOversRem = snapBallsRem / 6.0;
        int snapWicketsRem = Math.max(0, 10 - inn.wickets());

        double oversWeight = Math.abs(snapOversRem - query.oversRemaining()) / Math.max(1.0, maxOvers);
        double wicketsWeight = Math.abs(snapWicketsRem - query.wicketsRemaining()) / 10.0;
        double scoreScale = query.target() != null ? Math.max(40.0, query.target()) : 160.0;
        double scoreWeight = Math.abs(inn.totalRuns() - query.score()) / scoreScale;

        double distance = (oversWeight * 3.2) + (wicketsWeight * 2.5) + (scoreWeight * 1.4);

        if (query.inningsNumber() == 2 && query.target() != null && inn.targetRuns() != null) {
            int queryReqRuns = Math.max(0, query.target() - query.score());
            int snapReqRuns = Math.max(0, inn.targetRuns() - inn.totalRuns());
            double reqScale = Math.max(25.0, query.target());
            distance += (Math.abs(snapReqRuns - queryReqRuns) / reqScale) * 2.2;

            double queryRrr = query.requiredRunRate() != null
                    ? query.requiredRunRate()
                    : (query.oversRemaining() > 0 ? queryReqRuns / query.oversRemaining() : 15.0);
            double snapRrr = snapOversRem > 0 ? snapReqRuns / snapOversRem : 15.0;
            distance += (Math.min(12.0, Math.abs(snapRrr - queryRrr)) / 12.0) * 2.5;
        }

        return 100.0 * Math.exp(-distance * 1.35);
    }
}
