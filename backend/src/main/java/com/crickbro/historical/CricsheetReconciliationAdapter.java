package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InvalidMatchStateException;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.CricsheetParser.CricsheetMetadata;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.CricsheetParser.ParsedSuperOverEvent;
import com.crickbro.service.CricsheetParser.RawInningsSummary;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only adapter translating Cricsheet matches into MatchEngine inputs
 * for Phase 16 / Phase 24 cricket-semantic reconciliation and data-quality reporting.
 *
 * <p>MatchEngine.java remains authoritative and unchanged.
 */
public final class CricsheetReconciliationAdapter {

    public static final Set<String> CURATED_FORMATS = Set.of("IPL", "T20I", "ODI");
    public static final String UNKNOWN_FORMAT = "UNKNOWN";
    public static final String WOMENS_BUCKET = "WOMENS";
    public static final String T20_DOMESTIC_BUCKET = "T20_DOMESTIC";
    public static final String ODM_BUCKET = "ODM";
    public static final String TEST_BUCKET = "TEST";
    public static final String MDM_BUCKET = "MDM";
    public static final Set<String> TRACKED_BUCKETS = Set.of(
            "IPL", "T20I", "ODI", WOMENS_BUCKET, T20_DOMESTIC_BUCKET, ODM_BUCKET, TEST_BUCKET, MDM_BUCKET, UNKNOWN_FORMAT
    );
    /**
     * Demonstrably non-scoring Cricsheet {@code info.missing} metadata keys verified across
     * IPL/T20I/ODI archives. Omissions are recorded as provenance warnings without quarantining.
     * Scoring-critical or unknown keys remain strictly quarantined.
     */
    public static final Set<String> NON_SCORING_MISSING_METADATA_FIELDS = Set.of(
            "umpires", "player_of_match", "reviews", "powerplays"
    );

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
            int replayedLegalBalls,
            String detail
    ) {
        public InningsDiscrepancy(
                int inningsNumber,
                int expectedRuns,
                int replayedRuns,
                int expectedWickets,
                int replayedWickets,
                int expectedLegalBalls,
                int replayedLegalBalls
        ) {
            this(inningsNumber, expectedRuns, replayedRuns, expectedWickets, replayedWickets, expectedLegalBalls, replayedLegalBalls, null);
        }
    }

    public record ReconciliationResult(
            RecordStatus status,
            String curatedBucket,
            boolean mlEligible,
            boolean preserveRecord,
            List<String> reasons,
            List<InningsDiscrepancy> discrepancies
    ) {
        public static ReconciliationResult of(
                RecordStatus status,
                String curatedBucket,
                List<String> reasons,
                List<InningsDiscrepancy> discrepancies
        ) {
            boolean preserve = status == RecordStatus.RECONCILED || status == RecordStatus.EXCLUDED;
            return of(status, curatedBucket, preserve, reasons, discrepancies);
        }

        public static ReconciliationResult of(
                RecordStatus status,
                String curatedBucket,
                boolean preserveRecord,
                List<String> reasons,
                List<InningsDiscrepancy> discrepancies
        ) {
            return new ReconciliationResult(
                    status,
                    curatedBucket,
                    status.isMlEligible(),
                    preserveRecord,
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
        private final Map<String, String> reconciledMatchBuckets = new LinkedHashMap<>();
        private final List<String> mlEligibleMatchIds = new ArrayList<>();
        private final List<String> preservedExcludedMatchIds = new ArrayList<>();
        private final Map<String, List<String>> preservedExclusionReasons = new LinkedHashMap<>();
        private final java.util.Set<String> cricsheetDataVersions = new java.util.TreeSet<>();
        private final Map<String, Integer> metadataWarningCounts = new java.util.TreeMap<>();
        private final List<Map<String, Object>> metadataWarningsByMatch = new ArrayList<>();
        private int duplicateConflicts;

        public QualityReport() {
            byFormat.put("IPL", new FormatBucketCounts());
            byFormat.put("T20I", new FormatBucketCounts());
            byFormat.put("ODI", new FormatBucketCounts());
            byFormat.put(WOMENS_BUCKET, new FormatBucketCounts());
            byFormat.put(T20_DOMESTIC_BUCKET, new FormatBucketCounts());
            byFormat.put(ODM_BUCKET, new FormatBucketCounts());
            byFormat.put(TEST_BUCKET, new FormatBucketCounts());
            byFormat.put(MDM_BUCKET, new FormatBucketCounts());
            byFormat.put(UNKNOWN_FORMAT, new FormatBucketCounts());
        }

        public void record(String formatBucket, RecordStatus status) {
            record(formatBucket, status, null, false);
        }

        public void record(String formatBucket, RecordStatus status, UUID matchId, boolean hashConflict) {
            record(formatBucket, status, matchId, hashConflict, status == RecordStatus.RECONCILED, List.of());
        }

        public void record(
                String formatBucket,
                RecordStatus status,
                UUID matchId,
                boolean hashConflict,
                boolean mlEligibleForModel,
                List<String> reasons
        ) {
            String key = TRACKED_BUCKETS.contains(formatBucket) ? formatBucket : UNKNOWN_FORMAT;
            overall.record(status);
            byFormat.computeIfAbsent(key, k -> new FormatBucketCounts()).record(status);
            if (status == RecordStatus.RECONCILED && matchId != null) {
                String idStr = matchId.toString();
                reconciledMatchIds.add(idStr);
                reconciledMatchBuckets.put(idStr, key);
                if (mlEligibleForModel) {
                    mlEligibleMatchIds.add(idStr);
                }
            } else if (status == RecordStatus.EXCLUDED && matchId != null) {
                String idStr = matchId.toString();
                preservedExcludedMatchIds.add(idStr);
                if (reasons != null && !reasons.isEmpty()) {
                    preservedExclusionReasons.put(idStr, List.copyOf(reasons));
                }
            }
            if (hashConflict) {
                duplicateConflicts++;
            }
        }

        public List<String> getReconciledMatchIds() { return Collections.unmodifiableList(reconciledMatchIds); }
        public Map<String, String> getReconciledMatchBuckets() { return Collections.unmodifiableMap(reconciledMatchBuckets); }
        public List<String> getMlEligibleMatchIds() { return Collections.unmodifiableList(mlEligibleMatchIds); }
        public List<String> getPreservedExcludedMatchIds() { return Collections.unmodifiableList(preservedExcludedMatchIds); }
        public Map<String, List<String>> getPreservedExclusionReasons() { return Collections.unmodifiableMap(preservedExclusionReasons); }
        public void recordProvenanceMetadata(String dataVersion, String sourceFilename, UUID matchId, String canonicalMatchKey, List<String> warnings) {
            if (dataVersion != null && !dataVersion.isBlank()) {
                cricsheetDataVersions.add(dataVersion.trim());
            }
            if (warnings != null && !warnings.isEmpty()) {
                for (String w : warnings) {
                    if (w != null && !w.isBlank()) {
                        metadataWarningCounts.merge(w, 1, Integer::sum);
                    }
                }
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("sourceFilename", sourceFilename);
                entry.put("matchId", matchId != null ? matchId.toString() : null);
                entry.put("canonicalMatchKey", canonicalMatchKey);
                entry.put("warnings", List.copyOf(warnings));
                metadataWarningsByMatch.add(entry);
            }
        }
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
            root.put("preservedExcludedMatches", preservedExcludedMatchIds.size());
            root.put("preservedExcludedMatchIds", List.copyOf(preservedExcludedMatchIds));
            root.put("preservedExclusionReasons", new LinkedHashMap<>(preservedExclusionReasons));
            root.put("reconciledMatchIds", List.copyOf(reconciledMatchIds));
            root.put("reconciledMatchBuckets", new LinkedHashMap<>(reconciledMatchBuckets));
            root.put("mlEligibleMatches", mlEligibleMatchIds.size());
            root.put("mlEligibleMatchIds", List.copyOf(mlEligibleMatchIds));
            root.put("coverageSchemaVersion", 1);
            root.put("parserVersion", "cricsheet-parser-v2");
            root.put("cricsheetDataVersion", List.copyOf(cricsheetDataVersions));
            Map<String, Object> warningsObj = new LinkedHashMap<>();
            warningsObj.put("warningCounts", new java.util.TreeMap<>(metadataWarningCounts));
            warningsObj.put("byMatch", List.copyOf(metadataWarningsByMatch));
            root.put("metadataWarnings", warningsObj);
            return root;
        }
    }

    /**
     * Fail-closed curated bucket classifier when Cricsheet metadata (gender/team_type/raw match_type)
     * is unavailable: never maps untagged T20s to T20I or untagged ODMs to ODI.
     */
    public String classifyCuratedBucket(MatchFormat format, String competitionName) {
        return classifyCuratedBucket(format, competitionName, null, null, null);
    }

    public String classifyCuratedBucket(ParsedCricsheetMatch parsed) {
        if (parsed == null) {
            return UNKNOWN_FORMAT;
        }
        CricsheetMetadata meta = parsed.metadata();
        return classifyCuratedBucket(
                parsed.format(),
                parsed.competition(),
                meta != null ? meta.matchTypeRaw() : null,
                meta != null ? meta.teamType() : null,
                meta != null ? meta.gender() : null
        );
    }

    /**
     * Strict Phase 24 curated scope classifier:
     * <ul>
     *     <li>IPL: men's IPL (gender=male, raw match_type=T20, IPL event name, team_type absent or club)</li>
     *     <li>T20I: men's international T20 (gender=male, raw match_type=IT20 or T20 + team_type=international)</li>
     *     <li>ODI: men's international ODI (gender=male, raw match_type=ODI, team_type=international)</li>
     *     <li>Women's -> WOMENS, ODM -> ODM, other club T20 -> T20_DOMESTIC, Test/MDM -> TEST/MDM, missing/unverified -> UNKNOWN</li>
     * </ul>
     */
    public String classifyCuratedBucket(
            MatchFormat format,
            String competitionName,
            String rawMatchType,
            String teamType,
            String gender
    ) {
        String normGender = gender != null ? gender.trim().toLowerCase(Locale.ROOT) : "";
        String normTeamType = teamType != null ? teamType.trim().toLowerCase(Locale.ROOT) : "";
        String normMatchType = rawMatchType != null ? rawMatchType.trim().toUpperCase(Locale.ROOT) : "";

        if ("female".equals(normGender)) {
            return WOMENS_BUCKET;
        }
        if ("ODM".equals(normMatchType)) {
            return ODM_BUCKET;
        }
        if ("MDM".equals(normMatchType)) {
            return MDM_BUCKET;
        }
        if ("TEST".equals(normMatchType) || format == MatchFormat.TEST) {
            return TEST_BUCKET;
        }
        if (!"male".equals(normGender)) {
            return UNKNOWN_FORMAT;
        }

        if (format == MatchFormat.T20 || "T20".equals(normMatchType) || "IT20".equals(normMatchType)) {
            boolean isIplEvent = isIplCompetition(competitionName);
            if ("IT20".equals(normMatchType)) {
                return (normTeamType.isEmpty() || "international".equals(normTeamType)) ? "T20I" : UNKNOWN_FORMAT;
            }
            if (isIplEvent) {
                return (normTeamType.isEmpty() || "club".equals(normTeamType)) ? "IPL" : UNKNOWN_FORMAT;
            }
            if ("international".equals(normTeamType)) {
                return "T20I";
            }
            if ("club".equals(normTeamType)) {
                return T20_DOMESTIC_BUCKET;
            }
            return UNKNOWN_FORMAT;
        }

        if (format == MatchFormat.ODI || "ODI".equals(normMatchType)) {
            if ("ODI".equals(normMatchType) && "international".equals(normTeamType)) {
                return "ODI";
            }
            return UNKNOWN_FORMAT;
        }

        return UNKNOWN_FORMAT;
    }

    public static boolean isBucketCompatibleWithFormat(String bucket, MatchFormat format) {
        if (bucket == null || format == null) {
            return false;
        }
        return switch (bucket.trim().toUpperCase(Locale.ROOT)) {
            case "IPL", "T20I" -> format == MatchFormat.T20;
            case "ODI" -> format == MatchFormat.ODI;
            default -> false;
        };
    }

    public static boolean isMlEligibleWin(ParsedCricsheetMatch parsed, String curatedBucket, RecordStatus status) {
        if (status != RecordStatus.RECONCILED || parsed == null) {
            return false;
        }
        if (parsed.matchDate() == null || parsed.outcomeType() != MatchOutcomeType.WIN) {
            return false;
        }
        if (!isBucketCompatibleWithFormat(curatedBucket, parsed.format())) {
            return false;
        }
        String winner = parsed.winnerTeam() != null ? parsed.winnerTeam().trim() : "";
        if (winner.isEmpty()) {
            return false;
        }
        return winner.equalsIgnoreCase(parsed.teamA() != null ? parsed.teamA().trim() : "")
                || winner.equalsIgnoreCase(parsed.teamB() != null ? parsed.teamB().trim() : "");
    }

    private static boolean isIplCompetition(String competitionName) {
        if (competitionName == null) {
            return false;
        }
        String upper = competitionName.trim().toUpperCase(Locale.ROOT);
        return upper.contains("INDIAN PREMIER LEAGUE") || "IPL".equals(upper);
    }

    private String describeExclusionReason(String bucket, ParsedCricsheetMatch parsed) {
        CricsheetMetadata meta = parsed.metadata();
        String normGender = meta != null && meta.gender() != null ? meta.gender().trim().toLowerCase(Locale.ROOT) : "";
        return switch (bucket) {
            case WOMENS_BUCKET -> "Women's cricket preserved with metadata but excluded from initial curated ML eligibility";
            case T20_DOMESTIC_BUCKET -> "Non-IPL domestic/franchise T20 league preserved but excluded from curated buckets";
            case ODM_BUCKET -> "ODM match preserved but excluded from curated ODI bucket";
            case TEST_BUCKET, MDM_BUCKET -> "Non-curated format preserved: " + bucket;
            default -> {
                if (normGender.isEmpty()) {
                    yield "Unverified info.gender (missing) preserved but excluded from curated ML eligibility";
                }
                if (!"male".equals(normGender)) {
                    yield "Non-male info.gender '" + normGender + "' preserved but excluded from curated ML eligibility";
                }
                yield "Non-curated or unverified competition/team_type metadata: " + bucket;
            }
        };
    }

    /**
     * Reconcile a parsed Cricsheet match against MatchEngine (read-only), delegating through
     * the exact same pre-flight, NO_RESULT, outcome, margin, and Super Over guards as
     * {@link #reconcileWithReplayedState(ParsedCricsheetMatch, MatchState)}.
     */
    public ReconciliationResult reconcile(
            ParsedCricsheetMatch parsed,
            MatchEngine engine,
            MatchState initialState,
            List<BallEvent> translatedEvents,
            Map<Integer, int[]> expectedInningsTotals
    ) {
        if (parsed == null) {
            return ReconciliationResult.of(RecordStatus.EXCLUDED, UNKNOWN_FORMAT, false, List.of("Null parsed match"), List.of());
        }
        String bucket = classifyCuratedBucket(parsed);
        List<String> preFlightUnsupported = runPreFlightGuards(parsed, bucket);
        if (!preFlightUnsupported.isEmpty()) {
            return ReconciliationResult.of(RecordStatus.UNSUPPORTED_EVENT, bucket, false, preFlightUnsupported, List.of());
        }
        if (!CURATED_FORMATS.contains(bucket)) {
            return ReconciliationResult.of(
                    RecordStatus.EXCLUDED,
                    bucket,
                    true,
                    List.of(describeExclusionReason(bucket, parsed)),
                    List.of()
            );
        }

        MatchState replayed = engine.replay(initialState, translatedEvents);
        List<InningsDiscrepancy> discrepancies = new ArrayList<>();
        if (expectedInningsTotals != null) {
            for (Map.Entry<Integer, int[]> entry : expectedInningsTotals.entrySet()) {
                int innNum = entry.getKey();
                int[] exp = entry.getValue(); // [runs, wickets, legalBalls]
                var inn = replayed.innings(innNum);
                int repRuns = inn != null ? inn.totalRuns() : 0;
                int repWkts = inn != null ? inn.wickets() : 0;
                int repBalls = inn != null ? inn.legalBalls() : 0;
                if (repRuns != exp[0] || repWkts != exp[1] || repBalls != exp[2]) {
                    discrepancies.add(new InningsDiscrepancy(
                            innNum, exp[0], repRuns, exp[1], repWkts, exp[2], repBalls,
                            "Innings " + innNum + " totals mismatch (expected R/W/B="
                                    + exp[0] + "/" + exp[1] + "/" + exp[2]
                                    + ", replayed=" + repRuns + "/" + repWkts + "/" + repBalls + ")"
                    ));
                }
            }
        }
        if (!discrepancies.isEmpty()) {
            return ReconciliationResult.of(
                    RecordStatus.CRITICAL_MISMATCH,
                    bucket,
                    false,
                    discrepancies.stream().map(InningsDiscrepancy::detail).toList(),
                    discrepancies
            );
        }
        return reconcileWithReplayedState(parsed, replayed);
    }

    /**
     * Public pre-flight guard evaluation so callers (e.g., OfflineArchiveHarness, HistoricalIngestionService)
     * reject unsupported D/L, revised-overs, non-6-ball, missing-date, and scoring-critical info.missing
     * records BEFORE entering MatchEngine replay.
     */
    public List<String> evaluatePreFlightGuards(ParsedCricsheetMatch parsed, String bucket) {
        if (parsed == null) {
            return List.of();
        }
        return runPreFlightGuards(parsed, bucket != null ? bucket : UNKNOWN_FORMAT);
    }

    /**
     * Extracts deterministic provenance warnings for whitelisted non-scoring {@code info.missing}
     * omissions (never returns scoring-critical keys).
     */
    public List<String> extractNonScoringMissingWarnings(ParsedCricsheetMatch parsed) {
        if (parsed == null || parsed.metadata() == null || !parsed.metadata().missingDataFlagged()) {
            return List.of();
        }
        List<String> fields = parsed.metadata().missingFields();
        if (fields == null || fields.isEmpty()) {
            return List.of();
        }
        List<String> warnings = new ArrayList<>();
        for (String f : fields) {
            String norm = f != null ? f.trim().toLowerCase(Locale.ROOT) : "";
            if (!norm.isEmpty() && NON_SCORING_MISSING_METADATA_FIELDS.contains(norm)) {
                warnings.add("Non-scoring metadata omitted in info.missing: " + norm);
            }
        }
        Collections.sort(warnings);
        return List.copyOf(warnings);
    }

    private List<String> runPreFlightGuards(ParsedCricsheetMatch parsed, String bucket) {
        CricsheetMetadata meta = parsed.metadata();
        List<String> unsupportedReasons = new ArrayList<>();
        if (meta != null && meta.ballsPerOver() != null && meta.ballsPerOver() != 6) {
            unsupportedReasons.add("Unsupported balls_per_over: " + meta.ballsPerOver() + " (only 6-ball overs supported)");
        }
        boolean zeroDeliveries = parsed.events() == null || parsed.events().isEmpty();
        if (meta != null && meta.invalidDateFlagged()) {
            unsupportedReasons.add("Invalid info.dates value; cannot ingest without a valid match date or fabricate event_timestamp");
        } else if (parsed.matchDate() == null && !zeroDeliveries) {
            unsupportedReasons.add("Missing info.dates on match with deliveries; cannot persist ball_events without fabricating event_timestamp (NOT NULL in V1)");
        }
        if (meta != null && meta.missingDataFlagged()) {
            List<String> missing = meta.missingFields() != null ? meta.missingFields() : List.of();
            List<String> criticalMissing = new ArrayList<>();
            for (String f : missing) {
                String norm = f != null ? f.trim().toLowerCase(Locale.ROOT) : "";
                if (norm.isEmpty() || !NON_SCORING_MISSING_METADATA_FIELDS.contains(norm)) {
                    criticalMissing.add(f != null && !f.isBlank() ? f : "unspecified");
                }
            }
            if (missing.isEmpty() || !criticalMissing.isEmpty()) {
                String fields = !criticalMissing.isEmpty()
                        ? String.join(", ", criticalMissing)
                        : "unspecified";
                unsupportedReasons.add("Cricsheet info.missing flags incomplete source data: " + fields);
            }
        }
        if (meta != null && meta.outcomeMethod() != null && !meta.outcomeMethod().isBlank()) {
            unsupportedReasons.add("Adjusted-method match (" + meta.outcomeMethod()
                    + ") cannot be represented accurately without per-innings revised-overs schema support");
        }
        if (parsed.format() != MatchFormat.TEST && parsed.inningsMetadata() != null && parsed.oversPerInnings() != null) {
            int scheduledMaxBalls = parsed.oversPerInnings() * 6;
            for (ParsedInningsMeta innMeta : parsed.inningsMetadata()) {
                if (!innMeta.isSuperOver()) {
                    if (innMeta.revisedMaxLegalBalls() != null) {
                        if (innMeta.revisedMaxLegalBalls() != scheduledMaxBalls) {
                            unsupportedReasons.add("Innings " + innMeta.inningsNumber()
                                    + " has revised target.overs=" + innMeta.targetOvers()
                                    + " (" + innMeta.revisedMaxLegalBalls() + " legal balls)"
                                    + " differing from info.overs=" + parsed.oversPerInnings()
                                    + " (" + scheduledMaxBalls + " legal balls)"
                                    + " (unrepresentable in current ML features)");
                        }
                    } else if (innMeta.targetOvers() != null
                            && (!Double.isFinite(innMeta.targetOvers())
                                || Math.abs(innMeta.targetOvers() - parsed.oversPerInnings()) > 1e-9)) {
                        unsupportedReasons.add("Innings " + innMeta.inningsNumber()
                                + " has revised target.overs=" + innMeta.targetOvers()
                                + " differing from info.overs=" + parsed.oversPerInnings()
                                + " (unrepresentable in current schema/ML features)");
                    }
                }
            }
        }
        if (parsed.format() != MatchFormat.TEST
                && parsed.oversPerInnings() != null
                && parsed.rawInningsSummaries() != null
                && parsed.inningsMetadata() != null) {
            RawInningsSummary raw1 = parsed.rawInningsSummaries().get(1);
            ParsedInningsMeta inn2Meta = parsed.inningsMetadata().stream()
                    .filter(m -> !m.isSuperOver() && m.inningsNumber() == 2)
                    .findFirst().orElse(null);
            if (raw1 != null && inn2Meta != null && inn2Meta.targetRuns() != null) {
                int maxBalls = parsed.oversPerInnings() * 6;
                boolean inn1EndedEarly = raw1.legalBalls() < maxBalls
                        && (raw1.teamWickets() + raw1.absentHurtCount()) < MatchEngine.MAX_WICKETS;
                if (inn1EndedEarly && inn2Meta.targetRuns() != raw1.runs() + 1) {
                    unsupportedReasons.add("Shortened 1st innings with revised target (" + inn2Meta.targetRuns()
                            + " vs raw inn1+1=" + (raw1.runs() + 1)
                            + ") cannot be represented accurately without revised-overs schema support");
                }
            }
        }
        if (parsed.inningsMetadata() != null) {
            for (ParsedInningsMeta innMeta : parsed.inningsMetadata()) {
                if (!innMeta.isSuperOver() && (innMeta.inningsNumber() < 1 || innMeta.inningsNumber() > 2)) {
                    if (CURATED_FORMATS.contains(bucket) || innMeta.inningsNumber() < 1 || innMeta.inningsNumber() > 4) {
                        unsupportedReasons.add("Unsupported limited-overs innings number: " + innMeta.inningsNumber());
                    }
                }
                if (innMeta.isSuperOver() && innMeta.superOverRound() < 1) {
                    unsupportedReasons.add("Anomalous super over round: " + innMeta.superOverRound());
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
        if (parsed.rawInningsSummaries() != null) {
            for (RawInningsSummary raw : parsed.rawInningsSummaries().values()) {
                if (raw.hasInningsPenaltyRuns()) {
                    unsupportedReasons.add("Innings " + raw.inningsNumber() + " contains innings-level penalty_runs not attached to deliveries");
                }
            }
        }
        if (parsed.rawSuperOverSummaries() != null) {
            for (RawInningsSummary rawSo : parsed.rawSuperOverSummaries().values()) {
                if (rawSo.hasInningsPenaltyRuns()) {
                    unsupportedReasons.add("Super Over round " + rawSo.superOverRound() + " innings " + rawSo.inningsNumber()
                            + " contains innings-level penalty_runs");
                }
            }
        }
        return unsupportedReasons;
    }

    /**
     * Reconcile a parsed Cricsheet match against an already-replayed MatchEngine MatchState.
     * Uses independent raw JSON innings summaries (when available) and counts only team wickets
     * (excluding RETIRED_HURT) to match MatchEngine semantics.
     */
    public ReconciliationResult reconcileWithReplayedState(ParsedCricsheetMatch parsed, MatchState replayed) {
        if (parsed == null) {
            return ReconciliationResult.of(RecordStatus.EXCLUDED, UNKNOWN_FORMAT, false, List.of("Null parsed match"), List.of());
        }
        String bucket = classifyCuratedBucket(parsed);
        CricsheetMetadata meta = parsed.metadata();
        boolean zeroDeliveries = parsed.events() == null || parsed.events().isEmpty();

        List<String> unsupportedReasons = runPreFlightGuards(parsed, bucket);

        // Quarantine unsupported structures (e.g., non-6-ball overs, innings-level penalty runs) across all buckets
        if (!unsupportedReasons.isEmpty()) {
            return ReconciliationResult.of(RecordStatus.UNSUPPORTED_EVENT, bucket, false, unsupportedReasons, List.of());
        }

        // Preserve valid non-curated matches (women's, domestic T20, ODM, Test/MDM, unverified metadata) as EXCLUDED
        if (!CURATED_FORMATS.contains(bucket)) {
            return ReconciliationResult.of(
                    RecordStatus.EXCLUDED,
                    bucket,
                    true,
                    List.of(describeExclusionReason(bucket, parsed)),
                    List.of()
            );
        }

        // Compute independent expected per-innings totals from raw JSON summaries (preferred) or team-wicket-filtered parsed events
        Map<Integer, int[]> expectedByInnings = new LinkedHashMap<>();
        boolean hasAbsentHurt = false;
        boolean hasReplacements = false;
        int totalReplacements = 0;
        boolean hasNonBoundaryRuns = false;
        int totalNonBoundary = 0;
        int inn1AbsentHurt = 0;
        int inn2AbsentHurt = 0;
        boolean anyInningsAbsentHurtAllOut = false;
        if (parsed.rawInningsSummaries() != null && !parsed.rawInningsSummaries().isEmpty()) {
            for (Map.Entry<Integer, RawInningsSummary> entry : parsed.rawInningsSummaries().entrySet()) {
                RawInningsSummary raw = entry.getValue();
                if (raw.absentHurtCount() > 0) {
                    hasAbsentHurt = true;
                    if (entry.getKey() == 1) {
                        inn1AbsentHurt = raw.absentHurtCount();
                    } else if (entry.getKey() == 2) {
                        inn2AbsentHurt = raw.absentHurtCount();
                    }
                    if (raw.teamWickets() + raw.absentHurtCount() >= MatchEngine.MAX_WICKETS) {
                        anyInningsAbsentHurtAllOut = true;
                    }
                }
                if (raw.hasReplacements()) {
                    hasReplacements = true;
                    totalReplacements += Math.max(1, raw.replacementCount());
                }
                if (raw.hasNonBoundaryRuns()) {
                    hasNonBoundaryRuns = true;
                    totalNonBoundary += Math.max(1, raw.nonBoundaryCount());
                }
                expectedByInnings.put(entry.getKey(), new int[]{raw.runs(), raw.teamWickets(), raw.legalBalls()});
            }
        } else if (parsed.events() != null) {
            for (BallEvent ev : parsed.events()) {
                int[] acc = expectedByInnings.computeIfAbsent(ev.inningsNumber(), k -> new int[3]);
                acc[0] += ev.totalRuns();
                if (countsAsTeamWicket(ev)) {
                    acc[1] += 1;
                }
                if (ev.legalDelivery()) {
                    acc[2] += 1;
                }
            }
        }
        if (parsed.rawSuperOverSummaries() != null) {
            for (RawInningsSummary rawSo : parsed.rawSuperOverSummaries().values()) {
                if (rawSo.hasReplacements()) {
                    hasReplacements = true;
                    totalReplacements += Math.max(1, rawSo.replacementCount());
                }
                if (rawSo.hasNonBoundaryRuns()) {
                    hasNonBoundaryRuns = true;
                    totalNonBoundary += Math.max(1, rawSo.nonBoundaryCount());
                }
            }
        }

        // Preserve zero-delivery matches while strictly excluding them from ML-eligible reconciledMatchIds.
        // Reject contradictory payloads that have zero regulation deliveries but non-empty Super Over deliveries.
        // For NO_RESULT matches with deliveries, validate raw-vs-replay innings totals FIRST before preserving.
        if (zeroDeliveries) {
            if (parsed.superOverDeliveries() != null && !parsed.superOverDeliveries().isEmpty()) {
                return ReconciliationResult.of(
                        RecordStatus.UNSUPPORTED_EVENT,
                        bucket,
                        false,
                        List.of("Zero regulation deliveries with non-empty Super Over deliveries is unsupported"),
                        List.of()
                );
            }
            return ReconciliationResult.of(
                    RecordStatus.EXCLUDED,
                    bucket,
                    true,
                    List.of(parsed.outcomeType() == MatchOutcomeType.NO_RESULT
                            ? "Zero-delivery NO_RESULT match preserved but excluded from ML-eligible reconciled IDs"
                            : "Zero-delivery match preserved but excluded from ML-eligible reconciled IDs"),
                    List.of()
            );
        }

        List<InningsDiscrepancy> discrepancies = new ArrayList<>();
        List<String> mismatchReasons = new ArrayList<>();
        if (replayed == null) {
            String msg = "MatchEngine replay produced null state";
            discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, msg));
            mismatchReasons.add(msg);
        } else {
            for (Map.Entry<Integer, int[]> entry : expectedByInnings.entrySet()) {
                int innNum = entry.getKey();
                int[] exp = entry.getValue();
                var inn = replayed.innings(innNum);
                int repRuns = inn != null ? inn.totalRuns() : 0;
                int repWkts = inn != null ? inn.wickets() : 0;
                int repBalls = inn != null ? inn.legalBalls() : 0;
                if (repRuns != exp[0] || repWkts != exp[1] || repBalls != exp[2]) {
                    String detail = "Innings " + innNum + " mismatch: expected R/W/B="
                            + exp[0] + "/" + exp[1] + "/" + exp[2]
                            + ", replayed R/W/B=" + repRuns + "/" + repWkts + "/" + repBalls;
                    discrepancies.add(new InningsDiscrepancy(innNum, exp[0], repRuns, exp[1], repWkts, exp[2], repBalls, detail));
                    mismatchReasons.add(detail);
                }
            }

            if (parsed.outcomeType() == MatchOutcomeType.NO_RESULT) {
                if (!discrepancies.isEmpty()) {
                    return ReconciliationResult.of(RecordStatus.CRITICAL_MISMATCH, bucket, false, mismatchReasons, discrepancies);
                }
                return ReconciliationResult.of(
                        RecordStatus.EXCLUDED,
                        bucket,
                        true,
                        List.of("NO_RESULT match validated against raw totals and preserved, excluded from ML-eligible reconciled IDs"),
                        List.of()
                );
            }

            // Validate tiebreaker winner belongs to participating teams when present
            if (meta != null && meta.tieBreakerWinner() != null && !meta.tieBreakerWinner().isBlank()) {
                String tb = meta.tieBreakerWinner().trim();
                boolean validParticipant = tb.equalsIgnoreCase(parsed.teamA() != null ? parsed.teamA().trim() : "")
                        || tb.equalsIgnoreCase(parsed.teamB() != null ? parsed.teamB().trim() : "");
                if (!validParticipant) {
                    String detail = "Tiebreaker winner '" + tb + "' is not one of the participating teams ("
                            + parsed.teamA() + ", " + parsed.teamB() + ")";
                    discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
                    mismatchReasons.add(detail);
                }
            }

            String outcomeMethod = meta != null ? meta.outcomeMethod() : null;
            if (replayed.status() == MatchStatus.COMPLETED) {
                if (parsed.outcomeType() != null
                        && parsed.outcomeType() != MatchOutcomeType.IN_PROGRESS
                        && parsed.outcomeType() != replayed.outcomeType()) {
                    String detail = "Outcome type mismatch: expected=" + parsed.outcomeType()
                            + ", replayed=" + replayed.outcomeType();
                    discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
                    mismatchReasons.add(detail);
                }

                if (parsed.outcomeType() == MatchOutcomeType.WIN
                        && replayed.outcomeType() == MatchOutcomeType.WIN) {
                    String expectedWinner = parsed.winnerTeam() != null ? parsed.winnerTeam().trim() : "";
                    String replayedWinner = replayed.winnerTeam() != null ? replayed.winnerTeam().trim() : "";
                    if (replayedWinner.isEmpty()) {
                        String detail = "Replayed WIN outcome missing winnerTeam (expected='" + expectedWinner + "')";
                        discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
                        mismatchReasons.add(detail);
                    } else if (!expectedWinner.equalsIgnoreCase(replayedWinner)) {
                        String detail = "Winner mismatch: expected='" + expectedWinner
                                + "', replayed='" + replayedWinner + "'";
                        discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
                        mismatchReasons.add(detail);
                    } else if (outcomeMethod == null && meta != null) {
                        var inn1 = replayed.innings(1);
                        var inn2 = replayed.innings(2);
                        if (inn1 != null && inn2 != null) {
                            if (meta.outcomeByRuns() != null) {
                                int replayedMargin = inn1.totalRuns() - inn2.totalRuns();
                                if (replayedMargin != meta.outcomeByRuns()) {
                                    String detail = "Win margin (runs) mismatch: expected=" + meta.outcomeByRuns()
                                            + ", replayed=" + replayedMargin;
                                    discrepancies.add(new InningsDiscrepancy(0, meta.outcomeByRuns(), replayedMargin, 0, 0, 0, 0, detail));
                                    mismatchReasons.add(detail);
                                }
                            }
                            if (meta.outcomeByWickets() != null) {
                                int engineWktsLeft = MatchEngine.MAX_WICKETS - inn2.wickets();
                                int adjustedWktsLeft = Math.max(0, engineWktsLeft - inn2AbsentHurt);
                                if (engineWktsLeft != meta.outcomeByWickets()
                                        && !(inn2AbsentHurt > 0 && adjustedWktsLeft == meta.outcomeByWickets())) {
                                    String detail = "Win margin (wickets) mismatch: expected=" + meta.outcomeByWickets()
                                            + ", replayed=" + engineWktsLeft
                                            + (inn2AbsentHurt > 0 ? " (absent_hurt adjusted=" + adjustedWktsLeft + ")" : "");
                                    discrepancies.add(new InningsDiscrepancy(0, 0, 0, meta.outcomeByWickets(), engineWktsLeft, 0, 0, detail));
                                    mismatchReasons.add(detail);
                                }
                            }
                        }
                    }
                }
            } else if (parsed.outcomeType() == MatchOutcomeType.WIN || parsed.outcomeType() == MatchOutcomeType.TIE) {
                if (outcomeMethod != null && !outcomeMethod.isBlank()) {
                    unsupportedReasons.add("Adjusted-method (" + outcomeMethod + ") match ended before MatchEngine completion");
                } else if (hasAbsentHurt && anyInningsAbsentHurtAllOut) {
                    // Valid cricket all-out innings (teamWickets + absent_hurt >= 10) where unchanged MatchEngine stays IN_PROGRESS.
                    // Verify BOTH innings concluded and raw scores/outcome independently before preserving as EXCLUDED (never falsely RECONCILED).
                    validateAbsentHurtAllOutOutcome(
                            parsed, replayed, expectedByInnings, inn1AbsentHurt, inn2AbsentHurt,
                            discrepancies, mismatchReasons, unsupportedReasons
                    );
                } else if (hasAbsentHurt) {
                    unsupportedReasons.add("Match contains absent_hurt and ended before MatchEngine completion (not a 10-batter all-out)");
                } else {
                    String detail = "Incomplete replay for decided match: expected outcome=" + parsed.outcomeType()
                            + ", replayed status=" + replayed.status();
                    discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
                    mismatchReasons.add(detail);
                }
            } else if (parsed.outcomeType() == MatchOutcomeType.IN_PROGRESS) {
                return ReconciliationResult.of(
                        RecordStatus.EXCLUDED,
                        bucket,
                        true,
                        List.of("Incomplete IN_PROGRESS match preserved but excluded from ML-eligible reconciled IDs"),
                        discrepancies
                );
            }
        }

        // Replay supported Super Over deliveries through authoritative MatchEngine (1-over T20 semantics)
        if (parsed.superOverDeliveries() != null && !parsed.superOverDeliveries().isEmpty()) {
            MatchEngine soEngine = new MatchEngine();
            Map<Integer, List<ParsedSuperOverEvent>> byRound = new LinkedHashMap<>();
            for (ParsedSuperOverEvent soEv : parsed.superOverDeliveries()) {
                byRound.computeIfAbsent(soEv.superOverRound(), k -> new ArrayList<>()).add(soEv);
            }
            int finalRoundNum = byRound.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1);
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
                    UUID soMatchId = roundDeliveries.get(0).event().matchId() != null
                            ? roundDeliveries.get(0).event().matchId()
                            : UUID.randomUUID();
                    MatchState soState = MatchState.initialLimitedOvers(
                            soMatchId, teamA, teamB, batFirst, 1, MatchFormat.T20
                    );
                    Map<Integer, int[]> expectedSo = new LinkedHashMap<>();
                    Set<Integer> seenInnings = new LinkedHashSet<>();
                    for (ParsedSuperOverEvent soEv : roundDeliveries) {
                        BallEvent ev = soEv.event();
                        seenInnings.add(ev.inningsNumber());
                        if (ev.inningsNumber() == 2 && soState.currentInningsNumber() == 1) {
                            soState = soEngine.concludeLimitedOversInnings(soState, null);
                        }
                        if (parsed.rawSuperOverSummaries() == null || parsed.rawSuperOverSummaries().isEmpty()) {
                            int[] acc = expectedSo.computeIfAbsent(ev.inningsNumber(), k -> new int[3]);
                            acc[0] += ev.totalRuns();
                            if (countsAsTeamWicket(ev)) {
                                acc[1] += 1;
                            }
                            if (ev.legalDelivery()) {
                                acc[2] += 1;
                            }
                        }
                        soState = soEngine.apply(soState, ev);
                    }
                    if (parsed.rawSuperOverSummaries() != null && !parsed.rawSuperOverSummaries().isEmpty()) {
                        for (Integer innNum : seenInnings) {
                            RawInningsSummary rawSo = parsed.rawSuperOverSummaries().get(100 * round + innNum);
                            if (rawSo == null) {
                                unsupportedReasons.add("Missing raw Super Over summary for round=" + round + ", innings=" + innNum);
                            } else {
                                expectedSo.put(innNum, new int[]{rawSo.runs(), rawSo.teamWickets(), rawSo.legalBalls()});
                            }
                        }
                    }
                    for (Map.Entry<Integer, int[]> expEntry : expectedSo.entrySet()) {
                        int innNum = expEntry.getKey();
                        int[] exp = expEntry.getValue();
                        var inn = soState.innings(innNum);
                        int repRuns = inn != null ? inn.totalRuns() : 0;
                        int repWkts = inn != null ? inn.wickets() : 0;
                        int repBalls = inn != null ? inn.legalBalls() : 0;
                        if (repRuns != exp[0] || repWkts != exp[1] || repBalls != exp[2]) {
                            String detail = "Super Over round " + round + " innings " + innNum + " mismatch: expected R/W/B="
                                    + exp[0] + "/" + exp[1] + "/" + exp[2]
                                    + ", replayed R/W/B=" + repRuns + "/" + repWkts + "/" + repBalls;
                            discrepancies.add(new InningsDiscrepancy(
                                    100 * round + innNum, exp[0], repRuns, exp[1], repWkts, exp[2], repBalls, detail
                            ));
                            mismatchReasons.add(detail);
                        }
                    }
                    if (round == finalRoundNum
                            && soState.status() == MatchStatus.COMPLETED
                            && soState.outcomeType() == MatchOutcomeType.WIN
                            && meta != null
                            && meta.tieBreakerWinner() != null
                            && !meta.tieBreakerWinner().isBlank()) {
                        String soWinner = soState.winnerTeam() != null ? soState.winnerTeam().trim() : "";
                        String expectedTb = meta.tieBreakerWinner().trim();
                        if (!soWinner.isEmpty() && !soWinner.equalsIgnoreCase(expectedTb)) {
                            String detail = "Super Over tiebreaker winner mismatch: expected='" + expectedTb
                                    + "', replayed='" + soWinner + "'";
                            discrepancies.add(new InningsDiscrepancy(100 * round, 0, 0, 0, 0, 0, 0, detail));
                            mismatchReasons.add(detail);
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
            return ReconciliationResult.of(RecordStatus.UNSUPPORTED_EVENT, bucket, false, allReasons, discrepancies);
        }

        if (!discrepancies.isEmpty()) {
            return ReconciliationResult.of(
                    RecordStatus.CRITICAL_MISMATCH,
                    bucket,
                    false,
                    mismatchReasons,
                    discrepancies
            );
        }

        List<String> preservedReasons = new ArrayList<>();
        if (replayed != null && replayed.status() != MatchStatus.COMPLETED && hasAbsentHurt && anyInningsAbsentHurtAllOut) {
            preservedReasons.add("Valid absent_hurt all-out match (teamWickets + absent_hurt >= 10); preserved without marking RECONCILED because MatchEngine requires 10 team wickets");
        }
        if (hasReplacements) {
            preservedReasons.add("Match contains deliveries[].replacements (count=" + totalReplacements + ") persisted in V12 match_replacements; excluded from wp-features-v1 ML-eligible reconciled IDs");
        }
        if (hasNonBoundaryRuns) {
            preservedReasons.add("Match contains runs.non_boundary deliveries (count=" + totalNonBoundary + ") persisted in V12 ball_events.non_boundary; excluded from wp-features-v1 ML-eligible reconciled IDs");
        }
        if (!preservedReasons.isEmpty()) {
            return ReconciliationResult.of(RecordStatus.EXCLUDED, bucket, true, preservedReasons, List.of());
        }

        return ReconciliationResult.of(RecordStatus.RECONCILED, bucket, true, List.of(), List.of());
    }

    private static void validateAbsentHurtAllOutOutcome(
            ParsedCricsheetMatch parsed,
            MatchState replayed,
            Map<Integer, int[]> expectedByInnings,
            int inn1AbsentHurt,
            int inn2AbsentHurt,
            List<InningsDiscrepancy> discrepancies,
            List<String> mismatchReasons,
            List<String> unsupportedReasons
    ) {
        int[] inn1 = expectedByInnings.get(1);
        int[] inn2 = expectedByInnings.get(2);
        if (inn1 == null || inn2 == null || replayed.innings(1) == null || replayed.innings(2) == null) {
            String detail = "absent_hurt all-out match missing regulation innings 1 or 2 for outcome verification";
            discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
            mismatchReasons.add(detail);
            return;
        }
        int r1 = replayed.innings(1).totalRuns();
        int r2 = replayed.innings(2).totalRuns();
        int bpo = (parsed.metadata() != null && parsed.metadata().ballsPerOver() > 0)
                ? parsed.metadata().ballsPerOver()
                : CricsheetParser.DEFAULT_BALLS_PER_OVER;
        int maxOvers = (parsed.oversPerInnings() != null && parsed.oversPerInnings() > 0)
                ? parsed.oversPerInnings()
                : (parsed.format() == MatchFormat.ODI ? 50 : 20);
        int maxBalls = maxOvers * bpo;
        int inn1TeamWkts = replayed.innings(1).wickets();
        int inn1LegalBalls = replayed.innings(1).legalBalls();
        boolean inn1Concluded = inn1LegalBalls >= maxBalls
                || (inn1TeamWkts + inn1AbsentHurt) >= MatchEngine.MAX_WICKETS;
        if (!inn1Concluded) {
            unsupportedReasons.add(
                    "absent_hurt match innings 1 stopped early before completion (balls="
                            + inn1LegalBalls + "/" + maxBalls + ", teamWickets=" + inn1TeamWkts
                            + ", absentHurt=" + inn1AbsentHurt + ")"
            );
            return;
        }
        ParsedInningsMeta inn2Meta = parsed.inningsMetadata() != null
                ? parsed.inningsMetadata().stream().filter(m -> m.inningsNumber() == 2).findFirst().orElse(null)
                : null;
        int targetRuns = (inn2Meta != null && inn2Meta.targetRuns() != null)
                ? inn2Meta.targetRuns()
                : (r1 + 1);
        int inn2TeamWkts = replayed.innings(2).wickets();
        int inn2LegalBalls = replayed.innings(2).legalBalls();
        boolean inn2Concluded = r2 >= targetRuns
                || inn2LegalBalls >= maxBalls
                || (inn2TeamWkts + inn2AbsentHurt) >= MatchEngine.MAX_WICKETS;
        if (!inn2Concluded) {
            unsupportedReasons.add(
                    "absent_hurt match innings 2 stopped early before completion (runs="
                            + r2 + "/" + targetRuns + ", balls=" + inn2LegalBalls + "/" + maxBalls
                            + ", teamWickets=" + inn2TeamWkts + ", absentHurt=" + inn2AbsentHurt + ")"
            );
            return;
        }
        MatchOutcomeType derivedOutcome = r1 == r2 ? MatchOutcomeType.TIE : MatchOutcomeType.WIN;
        if (parsed.outcomeType() != derivedOutcome) {
            String detail = "absent_hurt all-out outcome mismatch: expected=" + parsed.outcomeType() + ", derived=" + derivedOutcome;
            discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
            mismatchReasons.add(detail);
            return;
        }
        if (derivedOutcome == MatchOutcomeType.WIN) {
            String derivedWinner = r1 > r2 ? replayed.innings(1).battingTeam() : replayed.innings(2).battingTeam();
            String expectedWinner = parsed.winnerTeam() != null ? parsed.winnerTeam().trim() : "";
            if (!expectedWinner.equalsIgnoreCase(derivedWinner.trim())) {
                String detail = "absent_hurt all-out winner mismatch: expected='" + expectedWinner + "', derived='" + derivedWinner + "'";
                discrepancies.add(new InningsDiscrepancy(0, 0, 0, 0, 0, 0, 0, detail));
                mismatchReasons.add(detail);
                return;
            }
            CricsheetMetadata meta = parsed.metadata();
            if (meta != null && meta.outcomeByRuns() != null) {
                int derivedMargin = r1 - r2;
                if (derivedMargin != meta.outcomeByRuns()) {
                    String detail = "absent_hurt all-out win margin (runs) mismatch: expected=" + meta.outcomeByRuns() + ", derived=" + derivedMargin;
                    discrepancies.add(new InningsDiscrepancy(0, meta.outcomeByRuns(), derivedMargin, 0, 0, 0, 0, detail));
                    mismatchReasons.add(detail);
                }
            }
            if (meta != null && meta.outcomeByWickets() != null) {
                int availableWktsLeft = Math.max(0, MatchEngine.MAX_WICKETS - replayed.innings(2).wickets() - inn2AbsentHurt);
                int engineWktsLeft = MatchEngine.MAX_WICKETS - replayed.innings(2).wickets();
                if (availableWktsLeft != meta.outcomeByWickets() && engineWktsLeft != meta.outcomeByWickets()) {
                    String detail = "absent_hurt all-out win margin (wickets) mismatch: expected=" + meta.outcomeByWickets() + ", available=" + availableWktsLeft;
                    discrepancies.add(new InningsDiscrepancy(0, 0, 0, meta.outcomeByWickets(), availableWktsLeft, 0, 0, detail));
                    mismatchReasons.add(detail);
                }
            }
        }
    }

    private static boolean countsAsTeamWicket(BallEvent ev) {
        return ev.wicket() && ev.dismissalType() != null && ev.dismissalType().countsAsTeamWicket();
    }
}
