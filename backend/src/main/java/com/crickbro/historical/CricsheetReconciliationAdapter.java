package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InvalidMatchStateException;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.CricsheetParser.ParsedSuperOverEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Read-only adapter translating Cricsheet matches into MatchEngine inputs
 * for Phase 16 cricket-semantic reconciliation and data-quality reporting.
 *
 * <p>MatchEngine.java remains authoritative and unchanged.
 */
public final class CricsheetReconciliationAdapter {

    public static final Set<String> CURATED_FORMATS = Set.of("IPL", "T20I", "ODI");
    public static final String UNKNOWN_FORMAT = "UNKNOWN";

    /**
     * Mutually exclusive terminal record statuses in deterministic precedence order:
     * EXCLUDED -> DUPLICATE -> UNSUPPORTED_EVENT -> CRITICAL_MISMATCH -> RECONCILED.
     */
    public enum RecordStatus {
        EXCLUDED,
        DUPLICATE,
        UNSUPPORTED_EVENT,
        CRITICAL_MISMATCH,
        RECONCILED;

        /**
         * ML eligibility is derived strictly from positive RECONCILED status.
         */
        public boolean isMlEligible() {
            return this == RECONCILED;
        }
    }

    public record InningsDiscrepancy(
            int inningsNumber,
            int expectedRuns,
            int replayedRuns,
            int expectedWickets,
            int replayedWickets,
            int expectedLegalBalls,
            int replayedLegalBalls
    ) {}

    public record ReconciliationResult(
            RecordStatus status,
            String curatedBucket,
            boolean mlEligible,
            List<String> reasons,
            List<InningsDiscrepancy> discrepancies
    ) {
        public static ReconciliationResult of(
                RecordStatus status,
                String curatedBucket,
                List<String> reasons,
                List<InningsDiscrepancy> discrepancies
        ) {
            return new ReconciliationResult(
                    status,
                    curatedBucket,
                    status.isMlEligible(),
                    List.copyOf(reasons),
                    List.copyOf(discrepancies)
            );
        }
    }

    public static final class FormatBucketCounts {
        private int totalArchiveFiles;
        private int excludedRecords;
        private int duplicateRecords;
        private int unsupportedEventQuarantined;
        private int criticalMismatches;
        private int reconciledMatches;

        public void record(RecordStatus status) {
            totalArchiveFiles++;
            switch (status) {
                case EXCLUDED -> excludedRecords++;
                case DUPLICATE -> duplicateRecords++;
                case UNSUPPORTED_EVENT -> unsupportedEventQuarantined++;
                case CRITICAL_MISMATCH -> criticalMismatches++;
                case RECONCILED -> reconciledMatches++;
            }
        }

        public int getTotalArchiveFiles() { return totalArchiveFiles; }
        public int getExcludedRecords() { return excludedRecords; }
        public int getDuplicateRecords() { return duplicateRecords; }
        public int getUnsupportedEventQuarantined() { return unsupportedEventQuarantined; }
        public int getCriticalMismatches() { return criticalMismatches; }
        public int getReconciledMatches() { return reconciledMatches; }
        public int getEligibleMatches() { return totalArchiveFiles - excludedRecords - duplicateRecords; }

        public boolean invariantHolds() {
            return totalArchiveFiles == excludedRecords
                    + duplicateRecords
                    + unsupportedEventQuarantined
                    + criticalMismatches
                    + reconciledMatches;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("totalArchiveFiles", totalArchiveFiles);
            m.put("excludedRecords", excludedRecords);
            m.put("duplicateRecords", duplicateRecords);
            m.put("eligibleMatches", getEligibleMatches());
            m.put("unsupportedEventQuarantined", unsupportedEventQuarantined);
            m.put("criticalMismatches", criticalMismatches);
            m.put("reconciledMatches", reconciledMatches);
            return m;
        }
    }

    public static final class QualityReport {
        private final FormatBucketCounts overall = new FormatBucketCounts();
        private final Map<String, FormatBucketCounts> byFormat = new LinkedHashMap<>();
        private final List<String> reconciledMatchIds = new ArrayList<>();
        private int duplicateConflicts;

        public QualityReport() {
            byFormat.put("IPL", new FormatBucketCounts());
            byFormat.put("T20I", new FormatBucketCounts());
            byFormat.put("ODI", new FormatBucketCounts());
            byFormat.put(UNKNOWN_FORMAT, new FormatBucketCounts());
        }

        public void record(String formatBucket, RecordStatus status) {
            record(formatBucket, status, null, false);
        }

        public void record(String formatBucket, RecordStatus status, java.util.UUID matchId, boolean hashConflict) {
            String key = CURATED_FORMATS.contains(formatBucket) ? formatBucket : UNKNOWN_FORMAT;
            overall.record(status);
            byFormat.computeIfAbsent(key, k -> new FormatBucketCounts()).record(status);
            if (status == RecordStatus.RECONCILED && matchId != null) {
                reconciledMatchIds.add(matchId.toString());
            }
            if (hashConflict) {
                duplicateConflicts++;
            }
        }

        public List<String> getReconciledMatchIds() { return Collections.unmodifiableList(reconciledMatchIds); }
        public int getDuplicateConflicts() { return duplicateConflicts; }
        public FormatBucketCounts getOverall() { return overall; }
        public Map<String, FormatBucketCounts> getByFormat() { return Collections.unmodifiableMap(byFormat); }

        public boolean allInvariantsHold() {
            if (!overall.invariantHolds()) {
                return false;
            }
            for (FormatBucketCounts c : byFormat.values()) {
                if (!c.invariantHolds()) {
                    return false;
                }
            }
            return true;
        }

        public Map<String, Object> toCoverageJsonMap() {
            Map<String, Object> root = new LinkedHashMap<>(overall.toMap());
            Map<String, Object> formats = new LinkedHashMap<>();
            for (Map.Entry<String, FormatBucketCounts> e : byFormat.entrySet()) {
                formats.put(e.getKey(), e.getValue().toMap());
            }
            root.put("byFormat", formats);
            root.put("duplicateConflicts", duplicateConflicts);
            root.put("reconciledMatchIds", List.copyOf(reconciledMatchIds));
            return root;
        }
    }

    /**
     * Classify a match into IPL, T20I, ODI, or UNKNOWN (for unclassifiable/malformed records).
     */
    public String classifyCuratedBucket(MatchFormat format, String competitionName) {
        if (competitionName != null && competitionName.toUpperCase(Locale.ROOT).contains("INDIAN PREMIER LEAGUE")) {
            return "IPL";
        }
        if (format == null) {
            return UNKNOWN_FORMAT;
        }
        return switch (format) {
            case T20 -> "T20I";
            case ODI -> "ODI";
            default -> UNKNOWN_FORMAT;
        };
    }

    /**
     * Reconcile a parsed Cricsheet match against MatchEngine (read-only).
     * Deterministic precedence: UNSUPPORTED_EVENT -> CRITICAL_MISMATCH -> RECONCILED.
     */
    public ReconciliationResult reconcile(
            ParsedCricsheetMatch parsed,
            MatchEngine engine,
            MatchState initialState,
            List<BallEvent> translatedEvents,
            Map<Integer, int[]> expectedInningsTotals
    ) {
        if (parsed == null) {
            return ReconciliationResult.of(RecordStatus.EXCLUDED, UNKNOWN_FORMAT, List.of("Null parsed match"), List.of());
        }
        String bucket = classifyCuratedBucket(parsed.format(), parsed.competition());
        if (!CURATED_FORMATS.contains(bucket)) {
            return ReconciliationResult.of(
                    RecordStatus.EXCLUDED,
                    bucket,
                    List.of("Non-curated format/competition: " + bucket),
                    List.of()
            );
        }

        List<String> unsupportedReasons = new ArrayList<>();
        if (parsed.inningsMetadata() != null) {
            for (ParsedInningsMeta meta : parsed.inningsMetadata()) {
                if (!meta.isSuperOver() && (meta.inningsNumber() < 1 || meta.inningsNumber() > 4)) {
                    unsupportedReasons.add("Unsupported regulation innings number: " + meta.inningsNumber());
                }
                if (meta.isSuperOver() && meta.superOverRound() < 1) {
                    unsupportedReasons.add("Anomalous super over round: " + meta.superOverRound());
                }
            }
        }

        MatchState replayed = engine.replay(initialState, translatedEvents);
        List<InningsDiscrepancy> discrepancies = new ArrayList<>();

        for (Map.Entry<Integer, int[]> entry : expectedInningsTotals.entrySet()) {
            int innNum = entry.getKey();
            int[] exp = entry.getValue(); // [runs, wickets, legalBalls]
            var inn = replayed.innings(innNum);
            int repRuns = inn != null ? inn.totalRuns() : 0;
            int repWkts = inn != null ? inn.wickets() : 0;
            int repBalls = inn != null ? inn.legalBalls() : 0;
            if (repRuns != exp[0] || repWkts != exp[1] || repBalls != exp[2]) {
                discrepancies.add(new InningsDiscrepancy(innNum, exp[0], repRuns, exp[1], repWkts, exp[2], repBalls));
            }
        }

        if (!unsupportedReasons.isEmpty()) {
            List<String> allReasons = new ArrayList<>(unsupportedReasons);
            if (!discrepancies.isEmpty()) {
                allReasons.add("Also had " + discrepancies.size() + " innings discrepancy(ies)");
            }
            return ReconciliationResult.of(RecordStatus.UNSUPPORTED_EVENT, bucket, allReasons, discrepancies);
        }

        if (!discrepancies.isEmpty()) {
            return ReconciliationResult.of(
                    RecordStatus.CRITICAL_MISMATCH,
                    bucket,
                    List.of("Innings-level reconciliation mismatch count: " + discrepancies.size()),
                    discrepancies
            );
        }

        return ReconciliationResult.of(RecordStatus.RECONCILED, bucket, List.of(), List.of());
    }

    /**
     * Reconcile a parsed Cricsheet match against an already-replayed MatchEngine MatchState.
     * Computes expected per-innings runs, wickets, and legal balls from parsed events and compares
     * against MatchEngine state, plus checks Super Over & outcome consistency.
     */
    public ReconciliationResult reconcileWithReplayedState(ParsedCricsheetMatch parsed, MatchState replayed) {
        if (parsed == null) {
            return ReconciliationResult.of(RecordStatus.EXCLUDED, UNKNOWN_FORMAT, List.of("Null parsed match"), List.of());
        }
        String bucket = classifyCuratedBucket(parsed.format(), parsed.competition());
        if (!CURATED_FORMATS.contains(bucket)) {
            return ReconciliationResult.of(
                    RecordStatus.EXCLUDED,
                    bucket,
                    List.of("Non-curated format/competition: " + bucket),
                    List.of()
            );
        }

        List<String> unsupportedReasons = new ArrayList<>();
        if (parsed.inningsMetadata() != null) {
            for (ParsedInningsMeta meta : parsed.inningsMetadata()) {
                if (!meta.isSuperOver() && (meta.inningsNumber() < 1 || meta.inningsNumber() > 2)) {
                    unsupportedReasons.add("Unsupported limited-overs innings number: " + meta.inningsNumber());
                }
                if (meta.isSuperOver() && meta.superOverRound() < 1) {
                    unsupportedReasons.add("Anomalous super over round: " + meta.superOverRound());
                }
            }
        }
        if (parsed.superOverInningsMetadata() != null) {
            for (ParsedInningsMeta soMeta : parsed.superOverInningsMetadata()) {
                if (!soMeta.isSuperOver() || soMeta.superOverRound() < 1
                        || (soMeta.inningsNumber() != 1 && soMeta.inningsNumber() != 2)) {
                    unsupportedReasons.add("Invalid Super Over metadata: round=" + soMeta.superOverRound()
                            + ", innings=" + soMeta.inningsNumber());
                }
            }
        }

        Map<Integer, int[]> expectedByInnings = new LinkedHashMap<>();
        if (parsed.events() != null) {
            for (BallEvent ev : parsed.events()) {
                int[] acc = expectedByInnings.computeIfAbsent(ev.inningsNumber(), k -> new int[3]);
                acc[0] += ev.totalRuns();
                if (ev.wicket()) {
                    acc[1] += 1;
                }
                if (ev.legalDelivery()) {
                    acc[2] += 1;
                }
            }
        }

        List<InningsDiscrepancy> discrepancies = new ArrayList<>();
        if (replayed == null) {
            discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0));
        } else {
            for (Map.Entry<Integer, int[]> entry : expectedByInnings.entrySet()) {
                int innNum = entry.getKey();
                int[] exp = entry.getValue();
                var inn = replayed.innings(innNum);
                int repRuns = inn != null ? inn.totalRuns() : 0;
                int repWkts = inn != null ? inn.wickets() : 0;
                int repBalls = inn != null ? inn.legalBalls() : 0;
                if (repRuns != exp[0] || repWkts != exp[1] || repBalls != exp[2]) {
                    discrepancies.add(new InningsDiscrepancy(innNum, exp[0], repRuns, exp[1], repWkts, exp[2], repBalls));
                }
            }

            if (replayed.status() == MatchStatus.COMPLETED
                    && parsed.outcomeType() != null
                    && parsed.outcomeType() != MatchOutcomeType.IN_PROGRESS
                    && parsed.outcomeType() != replayed.outcomeType()) {
                discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0));
            }

            if (replayed.status() == MatchStatus.COMPLETED
                    && parsed.outcomeType() == MatchOutcomeType.WIN
                    && replayed.outcomeType() == MatchOutcomeType.WIN
                    && replayed.winnerTeam() != null
                    && !replayed.winnerTeam().isBlank()) {
                String expectedWinner = parsed.winnerTeam() != null ? parsed.winnerTeam().trim() : "";
                String replayedWinner = replayed.winnerTeam().trim();
                if (!expectedWinner.equalsIgnoreCase(replayedWinner)) {
                    discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0));
                }
            }
        }

        // Replay supported Super Over deliveries through authoritative MatchEngine (1-over T20 semantics)
        if (parsed.superOverDeliveries() != null && !parsed.superOverDeliveries().isEmpty()) {
            MatchEngine soEngine = new MatchEngine();
            Map<Integer, List<ParsedSuperOverEvent>> byRound = new LinkedHashMap<>();
            for (ParsedSuperOverEvent soEv : parsed.superOverDeliveries()) {
                byRound.computeIfAbsent(soEv.superOverRound(), k -> new ArrayList<>()).add(soEv);
            }
            for (Map.Entry<Integer, List<ParsedSuperOverEvent>> roundEntry : byRound.entrySet()) {
                int round = roundEntry.getKey();
                if (round < 1) {
                    unsupportedReasons.add("Unsupported Super Over round: " + round);
                    continue;
                }
                List<ParsedSuperOverEvent> roundDeliveries = roundEntry.getValue();
                String teamA = parsed.teamA();
                String teamB = parsed.teamB();
                String batFirst = parsed.battingFirstTeam();
                if (parsed.superOverInningsMetadata() != null) {
                    for (ParsedInningsMeta m : parsed.superOverInningsMetadata()) {
                        if (m.superOverRound() == round && m.inningsNumber() == 1 && m.battingTeam() != null) {
                            batFirst = m.battingTeam();
                            teamA = m.battingTeam();
                            teamB = m.bowlingTeam() != null ? m.bowlingTeam() : teamB;
                            break;
                        }
                    }
                }
                try {
                    java.util.UUID soMatchId = roundDeliveries.get(0).event().matchId() != null
                            ? roundDeliveries.get(0).event().matchId()
                            : java.util.UUID.randomUUID();
                    MatchState soState = MatchState.initialLimitedOvers(
                            soMatchId, teamA, teamB, batFirst, 1, MatchFormat.T20
                    );
                    Map<Integer, int[]> expectedSo = new LinkedHashMap<>();
                    for (ParsedSuperOverEvent soEv : roundDeliveries) {
                        BallEvent ev = soEv.event();
                        if (ev.inningsNumber() == 2 && soState.currentInningsNumber() == 1) {
                            soState = soEngine.concludeLimitedOversInnings(soState, null);
                        }
                        int[] acc = expectedSo.computeIfAbsent(ev.inningsNumber(), k -> new int[3]);
                        acc[0] += ev.totalRuns();
                        if (ev.wicket()) {
                            acc[1] += 1;
                        }
                        if (ev.legalDelivery()) {
                            acc[2] += 1;
                        }
                        soState = soEngine.apply(soState, ev);
                    }
                    for (Map.Entry<Integer, int[]> expEntry : expectedSo.entrySet()) {
                        int innNum = expEntry.getKey();
                        int[] exp = expEntry.getValue();
                        var inn = soState.innings(innNum);
                        int repRuns = inn != null ? inn.totalRuns() : 0;
                        int repWkts = inn != null ? inn.wickets() : 0;
                        int repBalls = inn != null ? inn.legalBalls() : 0;
                        if (repRuns != exp[0] || repWkts != exp[1] || repBalls != exp[2]) {
                            discrepancies.add(new InningsDiscrepancy(
                                    100 * round + innNum, exp[0], repRuns, exp[1], repWkts, exp[2], repBalls
                            ));
                        }
                    }
                } catch (UnsupportedCricketRuleException | InvalidMatchStateException ex) {
                    unsupportedReasons.add("Super Over round " + round + " unsupported: " + ex.getMessage());
                }
            }
        }

        if (!unsupportedReasons.isEmpty()) {
            List<String> allReasons = new ArrayList<>(unsupportedReasons);
            if (!discrepancies.isEmpty()) {
                allReasons.add("Also had " + discrepancies.size() + " innings discrepancy(ies)");
            }
            return ReconciliationResult.of(RecordStatus.UNSUPPORTED_EVENT, bucket, allReasons, discrepancies);
        }

        if (!discrepancies.isEmpty()) {
            return ReconciliationResult.of(
                    RecordStatus.CRITICAL_MISMATCH,
                    bucket,
                    List.of("Innings-level reconciliation mismatch count: " + discrepancies.size()),
                    discrepancies
            );
        }

        return ReconciliationResult.of(RecordStatus.RECONCILED, bucket, List.of(), List.of());
    }
}
