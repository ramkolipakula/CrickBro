package com.crickbro.intelligence;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Reproducible offline and archive backtesting pipeline for WinProbabilityService.
 * Measures Brier score, log loss, 10-bin calibration / ECE, and format/phase splits
 * directly from historical ball-by-ball snapshots and known match outcomes.
 */
@Service
public class WinProbabilityEvaluator {

    private final MatchEngine matchEngine;
    private final WinProbabilityService winProbabilityService;
    private final BowlingQuotaCalculator quotaCalculator;
    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallEventRepository ballEventRepository;
    private final CricsheetParser cricsheetParser;

    public WinProbabilityEvaluator(
            MatchEngine matchEngine,
            WinProbabilityService winProbabilityService,
            BowlingQuotaCalculator quotaCalculator,
            MatchRepository matchRepository,
            CricsheetParser cricsheetParser
    ) {
        this(matchEngine, winProbabilityService, quotaCalculator, matchRepository, null, null, cricsheetParser);
    }

    @Autowired
    public WinProbabilityEvaluator(
            MatchEngine matchEngine,
            WinProbabilityService winProbabilityService,
            BowlingQuotaCalculator quotaCalculator,
            @Autowired(required = false) MatchRepository matchRepository,
            @Autowired(required = false) InningsRepository inningsRepository,
            @Autowired(required = false) BallEventRepository ballEventRepository,
            CricsheetParser cricsheetParser
    ) {
        this.matchEngine = matchEngine;
        this.winProbabilityService = winProbabilityService;
        this.quotaCalculator = quotaCalculator;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.cricsheetParser = cricsheetParser;
    }

    @Transactional(readOnly = true)
    public WinProbabilityEvaluationReport evaluateArchive(String formatFilter) {
        if (matchRepository == null || inningsRepository == null || ballEventRepository == null) {
            return emptyReport("Canonical PostgreSQL archive repositories are unavailable.", formatFilter);
        }

        MatchFormat requestedFmt = parseFormatFilter(formatFilter);
        final int batchSize = 50;
        List<SnapshotPrediction> allSnapshots = new ArrayList<>();
        int evaluatedMatches = 0;
        int pageNum = 0;

        Page<MatchEntity> page;
        do {
            page = matchRepository.findCanonicalDecidedMatches(
                    requestedFmt != null,
                    requestedFmt != null ? requestedFmt : MatchFormat.T20,
                    PageRequest.of(pageNum, batchSize)
            );
            List<MatchEntity> batch = page.getContent();
            if (!batch.isEmpty()) {
                List<UUID> batchIds = batch.stream().map(MatchEntity::getId).toList();
                Map<UUID, List<InningsEntity>> inningsByMatch = inningsRepository
                        .findByMatchIdInOrderByMatchIdAscInningsNumberAsc(batchIds)
                        .stream()
                        .collect(Collectors.groupingBy(InningsEntity::getMatchId));
                Map<UUID, List<BallEvent>> eventsByMatch = ballEventRepository
                        .findByMatchIdInOrderByMatchIdAscInningsNumberAscEventSequenceAsc(batchIds)
                        .stream()
                        .collect(Collectors.groupingBy(
                                BallEventEntity::getMatchId,
                                Collectors.mapping(BallEventEntity::toDomain, Collectors.toList())
                        ));

                for (MatchEntity m : batch) {
                    List<InningsEntity> metaList = inningsByMatch.getOrDefault(m.getId(), List.of());
                    List<BallEvent> events = eventsByMatch.getOrDefault(m.getId(), List.of());
                    if (events.isEmpty()) continue;

                    List<SnapshotPrediction> matchSnaps = evaluatePersistedMatch(m, metaList, events);
                    if (!matchSnaps.isEmpty()) {
                        allSnapshots.addAll(matchSnaps);
                        evaluatedMatches++;
                    }
                }
            }
            pageNum++;
        } while (page.hasNext());

        if (evaluatedMatches == 0) {
            return emptyReport(
                    "0 completed canonical Cricsheet matches (with WIN or DRAW outcomes) found in PostgreSQL archive"
                            + (requestedFmt != null ? " for format " + requestedFmt.name() : "")
                            + ". Import completed Cricsheet matches to generate empirical backtest metrics.",
                    formatFilter
            );
        }

        return aggregateReport(
                evaluatedMatches,
                allSnapshots,
                "Canonical PostgreSQL Cricsheet Archive" + (requestedFmt != null ? " (" + requestedFmt.name() + ")" : " (All Formats)")
        );
    }

    public WinProbabilityEvaluationReport evaluateParsedMatches(
            List<ParsedCricsheetMatch> parsedMatches,
            String formatFilter,
            String datasetLabel
    ) {
        MatchFormat requestedFmt = parseFormatFilter(formatFilter);
        List<SnapshotPrediction> allSnapshots = new ArrayList<>();
        int evaluatedMatches = 0;

        for (ParsedCricsheetMatch parsed : parsedMatches) {
            if (requestedFmt != null && parsed.format() != requestedFmt) continue;
            if (parsed.outcomeType() != MatchOutcomeType.WIN && parsed.outcomeType() != MatchOutcomeType.DRAW) continue;
            if (parsed.events().isEmpty()) continue;

            List<SnapshotPrediction> matchSnaps = evaluateSingleParsedMatch(parsed);
            if (!matchSnaps.isEmpty()) {
                allSnapshots.addAll(matchSnaps);
                evaluatedMatches++;
            }
        }

        return aggregateReport(evaluatedMatches, allSnapshots, datasetLabel);
    }

    private List<SnapshotPrediction> evaluatePersistedMatch(
            MatchEntity match,
            List<InningsEntity> metaList,
            List<BallEvent> events
    ) {
        MatchState state = match.getFormat() == MatchFormat.TEST
                ? MatchState.initialTest(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(), match.getDaysScheduled())
                : MatchState.initialLimitedOvers(match.getId(), match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(),
                match.getOversPerInnings() != null ? match.getOversPerInnings() : 20, match.getFormat());

        Map<Integer, InningsEntity> metaByNum = metaList.stream()
                .collect(Collectors.toMap(InningsEntity::getInningsNumber, e -> e, (a, b) -> a));
        Map<Integer, List<BallEvent>> eventsByInn = events.stream()
                .collect(Collectors.groupingBy(BallEvent::inningsNumber));

        List<SnapshotPrediction> snaps = new ArrayList<>();
        int baseCadence = samplingCadenceOvers(match.getFormat(), match.getOversPerInnings());

        for (int innNum = 1; innNum <= state.maxInningsCount(); innNum++) {
            InningsEntity meta = metaByNum.get(innNum);
            List<BallEvent> innEvents = eventsByInn.getOrDefault(innNum, List.of());
            int legalInInn = (int) innEvents.stream().filter(BallEvent::legalDelivery).count();
            int effectiveStep = (legalInInn / 6) < baseCadence ? 1 : baseCadence;
            if (innNum == 2 && !innEvents.isEmpty() && state.format() != MatchFormat.TEST && state.currentInningsNumber() == 1) {
                state = matchEngine.concludeLimitedOversInnings(state, meta != null ? meta.getTargetRuns() : null);
            }
            if (innNum == 3 && meta != null && meta.isFollowOn() && state.format() == MatchFormat.TEST
                    && state.currentInningsNumber() == 3 && !state.followOnEnforced()) {
                state = matchEngine.enforceFollowOn(state);
            }

            for (BallEvent ev : innEvents) {
                if (state.status() == MatchStatus.COMPLETED) break;
                state = matchEngine.apply(state, ev);
                if (ev.legalDelivery() && state.status() != MatchStatus.COMPLETED) {
                    InningsState curr = state.currentInnings();
                    if (curr.legalBalls() > 0 && curr.legalBalls() % (effectiveStep * 6) == 0) {
                        captureSnapshot(state, match.getOutcomeType(), match.getWinnerTeam(), snaps);
                    }
                }
            }

            if (meta != null && meta.isDeclared() && state.status() != MatchStatus.COMPLETED
                    && state.currentInningsNumber() == innNum
                    && state.currentInnings().status() != InningsStatus.COMPLETED) {
                state = matchEngine.declareInnings(state, false);
            }
        }
        return snaps;
    }

    private List<SnapshotPrediction> evaluateSingleParsedMatch(ParsedCricsheetMatch parsed) {
        UUID tempId = parsed.events().isEmpty() ? UUID.randomUUID() : parsed.events().get(0).matchId();
        MatchState state = parsed.format() == MatchFormat.TEST
                ? MatchState.initialTest(tempId, parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(), parsed.daysScheduled())
                : MatchState.initialLimitedOvers(tempId, parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(),
                parsed.oversPerInnings() != null ? parsed.oversPerInnings() : 20, parsed.format());

        Map<Integer, ParsedInningsMeta> metaByNum = parsed.inningsMetadata().stream()
                .collect(Collectors.toMap(ParsedInningsMeta::inningsNumber, m -> m, (a, b) -> a));

        List<SnapshotPrediction> snaps = new ArrayList<>();
        int baseCadence = samplingCadenceOvers(parsed.format(), parsed.oversPerInnings());
        Map<Integer, Long> legalByInn = parsed.events().stream()
                .filter(BallEvent::legalDelivery)
                .collect(Collectors.groupingBy(BallEvent::inningsNumber, Collectors.counting()));

        for (BallEvent ev : parsed.events()) {
            if (state.status() == MatchStatus.COMPLETED) break;
            if (state.format() != MatchFormat.TEST && ev.inningsNumber() == 2 && state.currentInningsNumber() == 1) {
                ParsedInningsMeta m2 = metaByNum.get(2);
                state = matchEngine.concludeLimitedOversInnings(state, m2 != null ? m2.targetRuns() : null);
            }
            if (state.format() == MatchFormat.TEST && ev.inningsNumber() > state.currentInningsNumber()) {
                int curr = state.currentInningsNumber();
                ParsedInningsMeta prevMeta = metaByNum.get(curr);
                if (prevMeta != null && prevMeta.declared() && state.currentInnings().status() != InningsStatus.COMPLETED) {
                    state = matchEngine.declareInnings(state, false);
                }
            }
            if (state.format() == MatchFormat.TEST && ev.inningsNumber() == 3 && !state.followOnEnforced()) {
                ParsedInningsMeta m3 = metaByNum.get(3);
                if (m3 != null && m3.followOn()) {
                    state = matchEngine.enforceFollowOn(state);
                }
            }
            state = matchEngine.apply(state, ev);
            if (ev.legalDelivery() && state.status() != MatchStatus.COMPLETED) {
                InningsState curr = state.currentInnings();
                int legalInInn = legalByInn.getOrDefault(curr.inningsNumber(), 0L).intValue();
                int effectiveStep = (legalInInn / 6) < baseCadence ? 1 : baseCadence;
                if (curr.legalBalls() > 0 && curr.legalBalls() % (effectiveStep * 6) == 0) {
                    captureSnapshot(state, parsed.outcomeType(), parsed.winnerTeam(), snaps);
                }
            }
        }
        return snaps;
    }

    private void captureSnapshot(
            MatchState state,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            List<SnapshotPrediction> snaps
    ) {
        MatchSituation situation = quotaCalculator.fromLocalMatchState(state);
        WinProbabilityReport wp = winProbabilityService.evaluateLocalState(state, situation);
        String battingTeam = state.currentInnings().battingTeam();
        boolean battingWon = outcomeType == MatchOutcomeType.WIN
                && winnerTeam != null
                && winnerTeam.equalsIgnoreCase(battingTeam);
        double actualBinary = battingWon ? 1.0 : 0.0;
        double predProb = Math.max(0.0, Math.min(1.0, wp.battingWinProbability() / 100.0));
        String phase = classifyEvalPhase(state);

        snaps.add(new SnapshotPrediction(state.format(), phase, predProb, actualBinary));
    }

    private String classifyEvalPhase(MatchState state) {
        if (state.format() == MatchFormat.TEST) {
            return "TEST_MULTI_INNINGS";
        }
        InningsState inn = state.currentInnings();
        if (inn.inningsNumber() == 1) {
            return "FIRST_INNINGS";
        }
        int maxOvers = state.oversPerInnings() != null ? state.oversPerInnings() : 20;
        double pct = (inn.legalBalls() / 6.0) / Math.max(1.0, maxOvers);
        if (pct <= 0.30) return "POWERPLAY_CHASE";
        if (pct <= 0.75) return "MIDDLE_CHASE";
        return "DEATH_CHASE";
    }

    private int samplingCadenceOvers(MatchFormat format, Integer oversPerInnings) {
        if (format == MatchFormat.TEST) return 10;
        if (format == MatchFormat.ODI || (oversPerInnings != null && oversPerInnings > 25)) return 5;
        if (oversPerInnings != null && oversPerInnings <= 5) return 1;
        return 2;
    }

    private WinProbabilityEvaluationReport aggregateReport(
            int totalMatches,
            List<SnapshotPrediction> snaps,
            String sourceLabel
    ) {
        if (snaps.isEmpty()) {
            return emptyReport(
                    "Found " + totalMatches + " completed match(es), but no valid over-boundary snapshots could be sampled.",
                    sourceLabel
            );
        }

        Metrics overall = computeMetrics(snaps);
        List<CalibrationBin> bins = buildCalibrationBins(snaps);
        double ece = bins.stream()
                .filter(b -> b.count() > 0)
                .mapToDouble(b -> ((double) b.count() / snaps.size()) * Math.abs(b.meanPredictedProbability() - b.actualWinRate()))
                .sum();

        List<FormatEvaluationStats> formatBreakdown = snaps.stream()
                .collect(Collectors.groupingBy(SnapshotPrediction::format, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(e -> {
                    Metrics m = computeMetrics(e.getValue());
                    double fmtEce = buildCalibrationBins(e.getValue()).stream()
                            .filter(b -> b.count() > 0)
                            .mapToDouble(b -> ((double) b.count() / e.getValue().size()) * Math.abs(b.meanPredictedProbability() - b.actualWinRate()))
                            .sum();
                    return new FormatEvaluationStats(
                            e.getKey(), e.getValue().size(), m.brierScore(), m.logLoss(),
                            round4(fmtEce), m.accuracyAt50());
                })
                .toList();

        List<PhaseEvaluationStats> phaseBreakdown = snaps.stream()
                .collect(Collectors.groupingBy(SnapshotPrediction::phase, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(e -> {
                    Metrics m = computeMetrics(e.getValue());
                    return new PhaseEvaluationStats(e.getKey(), e.getValue().size(), m.brierScore(), m.logLoss(), m.accuracyAt50());
                })
                .toList();

        String honesty = String.format(
                Locale.US,
                "Empirical backtest measured across %d match(es) and %d over-boundary snapshot(s) from %s. Baseline resource model should only be considered calibrated when Brier score, log loss, and ECE remain low across a broad multi-season sample.",
                totalMatches, snaps.size(), sourceLabel
        );

        return new WinProbabilityEvaluationReport(
                totalMatches,
                snaps.size(),
                overall.brierScore(),
                overall.logLoss(),
                overall.accuracyAt50(),
                round4(ece),
                bins,
                formatBreakdown,
                phaseBreakdown,
                sourceLabel,
                honesty
        );
    }

    private Metrics computeMetrics(List<SnapshotPrediction> list) {
        double sumBrier = 0.0;
        double sumLogLoss = 0.0;
        int correct50 = 0;
        for (SnapshotPrediction s : list) {
            double p = s.predictedProb();
            double y = s.actualOutcome();
            double err = p - y;
            sumBrier += err * err;

            double clipped = Math.max(1e-6, Math.min(1.0 - 1e-6, p));
            sumLogLoss += -(y * Math.log(clipped) + (1.0 - y) * Math.log(1.0 - clipped));

            boolean predWin = p >= 0.5;
            boolean actualWin = y >= 0.5;
            if (predWin == actualWin) {
                correct50++;
            }
        }
        int n = list.size();
        return new Metrics(
                round4(sumBrier / n),
                round4(sumLogLoss / n),
                Math.round((correct50 * 1000.0) / n) / 10.0
        );
    }

    private List<CalibrationBin> buildCalibrationBins(List<SnapshotPrediction> snaps) {
        List<CalibrationBin> bins = new ArrayList<>(10);
        for (int b = 0; b < 10; b++) {
            double low = b * 0.1;
            double high = (b + 1) * 0.1;
            int idx = b;
            List<SnapshotPrediction> inBin = snaps.stream()
                    .filter(s -> idx == 9
                            ? (s.predictedProb() >= low && s.predictedProb() <= 1.0)
                            : (s.predictedProb() >= low && s.predictedProb() < high))
                    .toList();
            double meanPred = inBin.isEmpty() ? (low + 0.05)
                    : inBin.stream().mapToDouble(SnapshotPrediction::predictedProb).average().orElse(low + 0.05);
            double actualRate = inBin.isEmpty() ? 0.0
                    : inBin.stream().mapToDouble(SnapshotPrediction::actualOutcome).average().orElse(0.0);
            bins.add(new CalibrationBin(
                    String.format(Locale.US, "%d-%d%%", b * 10, (b + 1) * 10),
                    round4(low),
                    round4(high),
                    inBin.size(),
                    round4(meanPred),
                    round4(actualRate)
            ));
        }
        return List.copyOf(bins);
    }

    private WinProbabilityEvaluationReport emptyReport(String disclaimer, String sourceLabel) {
        return new WinProbabilityEvaluationReport(
                0, 0, 0.0, 0.0, 0.0, 0.0,
                buildCalibrationBins(List.of()),
                List.of(),
                List.of(),
                sourceLabel != null ? sourceLabel : "Canonical PostgreSQL Archive",
                disclaimer
        );
    }

    private static MatchFormat parseFormatFilter(String fmt) {
        if (fmt == null || fmt.isBlank() || "ALL".equalsIgnoreCase(fmt.trim())) {
            return null;
        }
        return MatchFormat.valueOf(fmt.trim().toUpperCase(Locale.ROOT));
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private record SnapshotPrediction(MatchFormat format, String phase, double predictedProb, double actualOutcome) {
    }

    private record Metrics(double brierScore, double logLoss, double accuracyAt50) {
    }

    public record CalibrationBin(
            String rangeLabel,
            double lowerBound,
            double upperBound,
            int count,
            double meanPredictedProbability,
            double actualWinRate
    ) {
    }

    public record FormatEvaluationStats(
            MatchFormat format,
            int snapshotsCount,
            double brierScore,
            double logLoss,
            double expectedCalibrationError,
            double accuracyAt50Percent
    ) {
    }

    public record PhaseEvaluationStats(
            String phase,
            int snapshotsCount,
            double brierScore,
            double logLoss,
            double accuracyAt50Percent
    ) {
    }

    public record WinProbabilityEvaluationReport(
            int totalMatchesEvaluated,
            int totalSnapshotsEvaluated,
            double brierScore,
            double logLoss,
            double accuracyAt50Percent,
            double expectedCalibrationError,
            List<CalibrationBin> calibrationBins,
            List<FormatEvaluationStats> formatBreakdown,
            List<PhaseEvaluationStats> phaseBreakdown,
            String datasetSource,
            String honestyDisclaimer
    ) {
    }
}
