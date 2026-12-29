package com.crickbro.historical.offline;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.InvalidMatchStateException;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.crickbro.historical.CricsheetReconciliationAdapter;
import com.crickbro.historical.CricsheetReconciliationAdapter.FormatBucketCounts;
import com.crickbro.historical.CricsheetReconciliationAdapter.ReconciliationResult;
import com.crickbro.historical.CricsheetReconciliationAdapter.RecordStatus;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.CricsheetParser.CanonicalMatchIdentity;
import com.crickbro.service.CricsheetParser.CricsheetMetadata;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.CricsheetParser.RawInningsSummary;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Strictly offline Phase 24-C harness for validating Cricsheet ZIP archives, producing
 * deterministic manifests, running in-memory dry-run reconciliation via the authoritative
 * {@link CricsheetParser}, {@link CricsheetReconciliationAdapter}, and {@link MatchEngine},
 * and emitting quality reports suitable for Phase 24-D approval.
 *
 * <p>Performs zero database writes, zero Spring context startup, and zero network access.
 */
public final class OfflineArchiveHarness {

    public static final String MANIFEST_SCHEMA_VERSION = "phase24d-manifest-v2";
    public static final String REPORT_SCHEMA_VERSION = "phase24d-quality-report-v2";
    public static final String HARNESS_VERSION = "2.0.0";
    public static final String PARSER_VERSION = "cricsheet-parser-v2";
    public static final String CLASSIFICATION_RULE_VERSION = "phase24d-rules-v2";
    public static final double PHASE_24D_MIN_RECONCILIATION_RATE = 0.995d;
    private static final long MIN_BYTES_FOR_RATIO_CHECK = 64L * 1024;
    private static final Pattern DRIVE_PREFIX_PATTERN = Pattern.compile("^[A-Za-z]:.*");
    private static final int MAX_SAMPLE_FILENAMES = 10;

    private final ObjectMapper objectMapper;
    private final CricsheetParser parser;
    private final CricsheetReconciliationAdapter adapter;
    private final MatchEngine matchEngine;
    private final Limits limits;

    public OfflineArchiveHarness() {
        this(Limits.defaults());
    }

    public OfflineArchiveHarness(Limits limits) {
        this.objectMapper = new ObjectMapper().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        this.parser = new CricsheetParser(this.objectMapper);
        this.adapter = new CricsheetReconciliationAdapter();
        this.matchEngine = new MatchEngine();
        this.limits = limits != null ? limits : Limits.defaults();
    }

    public record Limits(
            long maxArchiveBytes,
            long maxEntryBytes,
            long maxCumulativeDecompressedBytes,
            int maxEntries,
            double maxCompressionRatio
    ) {
        public Limits {
            long safeCeiling = Long.MAX_VALUE - 65_536L;
            if (maxArchiveBytes <= 0 || maxEntryBytes <= 0 || maxEntryBytes > safeCeiling
                    || maxCumulativeDecompressedBytes <= 0 || maxCumulativeDecompressedBytes > safeCeiling
                    || maxEntries <= 0
                    || !Double.isFinite(maxCompressionRatio) || maxCompressionRatio < 1.0d) {
                throw new IllegalArgumentException("OfflineArchiveHarness limits must be positive, finite, and overflow-safe");
            }
        }

        public static Limits defaults() {
            return new Limits(
                    250L * 1024 * 1024,
                    5L * 1024 * 1024,
                    500L * 1024 * 1024,
                    20_000,
                    100.0d
            );
        }
    }

    public record MatchIdCandidates(
            String externalMatchId,
            String cricsheetMatchId,
            String numericPrefixCandidate,
            String naturalMatchKey
    ) {
    }

    public record ManifestEntry(
            String sourceFilename,
            String entrySha256,
            String canonicalJsonSha256,
            String formatClassification,
            String matchDate,
            List<String> teams,
            MatchIdCandidates matchIdCandidates,
            String validationResult,
            boolean mlEligible,
            List<String> quarantineReasons,
            List<String> unusualFlags,
            List<String> metadataWarnings
    ) {
        public ManifestEntry(
                String sourceFilename,
                String entrySha256,
                String canonicalJsonSha256,
                String formatClassification,
                String matchDate,
                List<String> teams,
                MatchIdCandidates matchIdCandidates,
                String validationResult,
                boolean mlEligible,
                List<String> quarantineReasons,
                List<String> unusualFlags
        ) {
            this(sourceFilename, entrySha256, canonicalJsonSha256, formatClassification, matchDate, teams,
                    matchIdCandidates, validationResult, mlEligible, quarantineReasons, unusualFlags, List.of());
        }
    }

    public record RunMetadata(
            String harnessVersion,
            String sourceCommit,
            String parserVersion,
            String classificationRuleVersion,
            String cliCommand,
            String runTimestamp
    ) {
        public static RunMetadata deterministicDefault() {
            return new RunMetadata(
                    HARNESS_VERSION,
                    "unspecified",
                    PARSER_VERSION,
                    CLASSIFICATION_RULE_VERSION,
                    null,
                    null
            );
        }

        public static RunMetadata forCli(String sourceCommit, String cliCommand, String runTimestamp) {
            return new RunMetadata(
                    HARNESS_VERSION,
                    sourceCommit != null && !sourceCommit.isBlank() ? sourceCommit.trim() : "unknown",
                    PARSER_VERSION,
                    CLASSIFICATION_RULE_VERSION,
                    cliCommand,
                    runTimestamp
            );
        }
    }

    public record ArchiveManifest(
            String schemaVersion,
            String archiveName,
            String archiveFormat,
            long archiveSizeBytes,
            String archiveSha256,
            String archiveStatus,
            int entryCount,
            int nonJsonEntryCount,
            long totalDecompressedBytes,
            List<String> archiveErrors,
            List<ManifestEntry> entries,
            String deterministicContentSha256,
            RunMetadata runMetadata
    ) {
    }

    public record DuplicateIdentityRecord(
            String sourceFilename,
            String matchedSourceFilename,
            String matchKey,
            String kind,
            boolean hashConflict
    ) {
    }

    public record FormatQualitySummary(
            int totalEntries,
            int reconciledMatches,
            int excludedRecords,
            int duplicateRecords,
            int unsupportedEventQuarantined,
            int criticalMismatches,
            int eligibleMatches,
            Double reconciliationRate,
            int mlEligibleMatches
    ) {
    }

    public record DatasetEligibilityReport(
            int totalArchiveEntries,
            int persistedIfIngested,
            int reconciledMatches,
            int excludedRecords,
            int duplicateRecords,
            int unsupportedEventQuarantined,
            int criticalMismatches,
            int mlEligibleMatches,
            Map<String, Integer> mlEligibleByFormat,
            int excludedFromMlCount
    ) {
    }

    public record Phase24dApprovalSummary(
            String decision,
            double minReconciliationRateThreshold,
            Double observedOverallReconciliationRate,
            int eligibleMatchesDenominator,
            List<String> blockers
    ) {
    }

    public record ArchiveQualityReport(
            String schemaVersion,
            String archiveName,
            String archiveSha256,
            String archiveStatus,
            int overallEligibleMatches,
            Double overallReconciliationRate,
            Map<String, FormatQualitySummary> formatMetrics,
            Map<String, Integer> quarantineBreakdown,
            List<DuplicateIdentityRecord> duplicateIdentityReport,
            Map<String, Integer> unsupportedEventCounts,
            Map<String, List<String>> unsupportedEventSamples,
            Map<String, Integer> metadataWarningCounts,
            DatasetEligibilityReport datasetEligibilityReport,
            Phase24dApprovalSummary phase24dApprovalSummary,
            String deterministicContentSha256,
            RunMetadata runMetadata
    ) {
    }

    public record ValidationResult(ArchiveManifest manifest, ArchiveQualityReport report) {
        public String manifestJson() {
            return toDeterministicJson(manifest);
        }

        public String reportJson() {
            return toDeterministicJson(report);
        }

        public String deterministicManifestJson() {
            return toDeterministicJson(stripManifestRunMetadata(manifest));
        }

        public String deterministicReportJson() {
            return toDeterministicJson(stripReportRunMetadata(report));
        }
    }

    private record RawZipJsonEntry(
            String normalizedFilename,
            String entrySha256,
            byte[] rawBytes
    ) {
    }

    public ValidationResult validateArchive(Path archivePath) throws IOException {
        return validateArchive(archivePath, RunMetadata.deterministicDefault());
    }

    public ValidationResult validateArchive(Path archivePath, RunMetadata runMetadata) throws IOException {
        RunMetadata resolvedMetadata = runMetadata != null ? runMetadata : RunMetadata.deterministicDefault();
        if (archivePath == null) {
            throw new IllegalArgumentException("Archive path must not be null");
        }
        String archiveName = archivePath.getFileName() != null
                ? archivePath.getFileName().toString()
                : archivePath.toString();

        if (!Files.exists(archivePath) || !Files.isRegularFile(archivePath)) {
            return invalidArchiveResult(archiveName, 0L, "", "MISSING_OR_NOT_FILE",
                    List.of("Archive path does not exist or is not a regular file: " + archiveName),
                    resolvedMetadata);
        }

        long archiveSizeBytes = Files.size(archivePath);
        String archiveSha256 = sha256File(archivePath);
        if (archiveSizeBytes == 0L) {
            return invalidArchiveResult(archiveName, 0L, archiveSha256, "INVALID_ZIP",
                    List.of("Archive file is empty (0 bytes)"), resolvedMetadata);
        }
        if (archiveSizeBytes > limits.maxArchiveBytes()) {
            return invalidArchiveResult(archiveName, archiveSizeBytes, archiveSha256, "INVALID_ZIP",
                    List.of("Archive exceeds maxArchiveBytes limit (" + archiveSizeBytes + " > " + limits.maxArchiveBytes() + ")"),
                    resolvedMetadata);
        }

        List<RawZipJsonEntry> rawEntries = new ArrayList<>();
        List<String> archiveErrors = new ArrayList<>();
        int nonJsonCount = 0;
        long totalDecompressedBytes = 0L;

        try {
            ExtractOutcome extracted = extractAndValidateZip(archivePath, archiveSizeBytes);
            rawEntries.addAll(extracted.jsonEntries());
            nonJsonCount = extracted.nonJsonCount();
            totalDecompressedBytes = extracted.totalDecompressedBytes();
            archiveErrors.addAll(extracted.errors());
        } catch (IllegalArgumentException ex) {
            return invalidArchiveResult(archiveName, archiveSizeBytes, archiveSha256, "INVALID_ZIP",
                    List.of(ex.getMessage() != null ? ex.getMessage() : "Invalid ZIP archive"),
                    resolvedMetadata);
        }

        if (rawEntries.isEmpty() && archiveErrors.isEmpty()) {
            ArchiveManifest emptyManifest = createManifest(
                    archiveName,
                    archiveSizeBytes,
                    archiveSha256,
                    "EMPTY",
                    0,
                    nonJsonCount,
                    totalDecompressedBytes,
                    List.of(),
                    List.of(),
                    resolvedMetadata
            );
            ArchiveQualityReport emptyReport = buildQualityReport(
                    emptyManifest,
                    new FormatBucketCounts(),
                    new TreeMap<>(),
                    new TreeMap<>(),
                    new TreeMap<>(),
                    List.of(),
                    new TreeMap<>(),
                    new TreeMap<>(),
                    new TreeMap<>(),
                    resolvedMetadata
            );
            return new ValidationResult(emptyManifest, emptyReport);
        }

        // Deterministic processing order regardless of ZIP physical entry ordering
        rawEntries.sort(Comparator
                .comparing(RawZipJsonEntry::normalizedFilename)
                .thenComparing(RawZipJsonEntry::entrySha256));

        List<ManifestEntry> manifestEntries = new ArrayList<>(rawEntries.size());
        FormatBucketCounts overallCounts = new FormatBucketCounts();
        Map<String, FormatBucketCounts> bucketCounts = new TreeMap<>();
        Map<String, Integer> mlEligibleByFormat = new TreeMap<>();
        Map<String, Integer> quarantineBreakdown = new TreeMap<>();
        List<DuplicateIdentityRecord> duplicates = new ArrayList<>();
        Map<String, Integer> unusualCounts = new TreeMap<>();
        Map<String, Set<String>> unusualSamples = new TreeMap<>();
        Map<String, Integer> metadataWarningCounts = new TreeMap<>();

        // Deterministic in-memory deduplication registries
        Map<String, SeenEntry> seenFilenames = new TreeMap<>();
        Map<String, SeenEntry> seenCanonicalIds = new TreeMap<>();
        Map<String, SeenEntry> seenNaturalKeys = new TreeMap<>();
        Map<String, SeenEntry> seenCanonicalHashes = new TreeMap<>();

        for (RawZipJsonEntry raw : rawEntries) {
            String filenameKey = java.text.Normalizer
                    .normalize(raw.normalizedFilename(), java.text.Normalizer.Form.NFC)
                    .toLowerCase(Locale.ROOT);
            if (seenFilenames.containsKey(filenameKey)) {
                SeenEntry prior = seenFilenames.get(filenameKey);
                boolean hashConflict = !raw.entrySha256().equals(prior.entrySha256());
                duplicates.add(new DuplicateIdentityRecord(
                        raw.normalizedFilename(), prior.sourceFilename(), raw.normalizedFilename(),
                        hashConflict ? "CHANGED_PAYLOAD_CONFLICT" : "FILENAME_DUPLICATE", hashConflict
                ));
                String reason = hashConflict
                        ? "Duplicate archive filename with changed payload: " + raw.normalizedFilename()
                        : "Duplicate archive filename: " + raw.normalizedFilename();
                recordEntry(
                        manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                        new ManifestEntry(
                                raw.normalizedFilename(), raw.entrySha256(), null,
                                CricsheetReconciliationAdapter.UNKNOWN_FORMAT, null, List.of(),
                                new MatchIdCandidates(null, null, null, null),
                                RecordStatus.DUPLICATE.name(), false, List.of(reason), List.of()
                        )
                );
                continue;
            }

            String jsonContent;
            try {
                jsonContent = decodeStrictUtf8(raw.rawBytes(), raw.normalizedFilename());
            } catch (IllegalArgumentException ex) {
                seenFilenames.put(filenameKey, new SeenEntry(raw.normalizedFilename(), raw.entrySha256(), null));
                String reason = safeMessage(ex, "Invalid UTF-8 encoding");
                recordEntry(
                        manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                        new ManifestEntry(
                                raw.normalizedFilename(), raw.entrySha256(), null,
                                CricsheetReconciliationAdapter.UNKNOWN_FORMAT, null, List.of(),
                                new MatchIdCandidates(null, null, null, null),
                                RecordStatus.UNSUPPORTED_EVENT.name(), false, List.of(reason), List.of()
                        )
                );
                continue;
            }

            JsonNode root;
            String canonicalSha;
            try {
                root = parser.readJsonTree(jsonContent);
                canonicalSha = CricsheetParser.computeCanonicalJsonSha256(root);
            } catch (IllegalArgumentException ex) {
                seenFilenames.put(filenameKey, new SeenEntry(raw.normalizedFilename(), raw.entrySha256(), null));
                String reason = safeMessage(ex, "Invalid JSON syntax");
                recordEntry(
                        manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                        new ManifestEntry(
                                raw.normalizedFilename(), raw.entrySha256(), null,
                                CricsheetReconciliationAdapter.UNKNOWN_FORMAT, null, List.of(),
                                new MatchIdCandidates(null, null, null, null),
                                RecordStatus.UNSUPPORTED_EVENT.name(), false, List.of(reason), List.of()
                        )
                );
                continue;
            }

            CanonicalMatchIdentity identity;
            try {
                identity = CricsheetParser.normalizeMatchIdentity(raw.normalizedFilename(), canonicalSha);
            } catch (IllegalArgumentException ex) {
                seenFilenames.put(filenameKey, new SeenEntry(raw.normalizedFilename(), raw.entrySha256(), canonicalSha));
                String reason = safeMessage(ex, "Ambiguous or invalid canonical match identity");
                recordEntry(
                        manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                        new ManifestEntry(
                                raw.normalizedFilename(), raw.entrySha256(), canonicalSha,
                                CricsheetReconciliationAdapter.UNKNOWN_FORMAT, null, List.of(),
                                new MatchIdCandidates(null, null, null, null),
                                RecordStatus.UNSUPPORTED_EVENT.name(), false, List.of(reason), List.of()
                        )
                );
                continue;
            }

            UUID deterministicMatchId = UUID.nameUUIDFromBytes(canonicalSha.getBytes(StandardCharsets.UTF_8));
            ParsedCricsheetMatch parsed;
            try {
                parsed = parser.parse(root, canonicalSha, deterministicMatchId);
            } catch (UnsupportedCricketRuleException | IllegalArgumentException ex) {
                seenFilenames.put(filenameKey, new SeenEntry(raw.normalizedFilename(), raw.entrySha256(), canonicalSha));
                String reason = safeMessage(ex, "Unsupported or invalid Cricsheet payload");
                recordEntry(
                        manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                        new ManifestEntry(
                                raw.normalizedFilename(), raw.entrySha256(), canonicalSha,
                                CricsheetReconciliationAdapter.UNKNOWN_FORMAT, null, List.of(),
                                new MatchIdCandidates(identity.externalMatchId(), identity.cricsheetMatchId(),
                                        identity.numericPrefixCandidate(), null),
                                RecordStatus.UNSUPPORTED_EVENT.name(), false, List.of(reason), List.of()
                        )
                );
                continue;
            }

            String bucket = adapter.classifyCuratedBucket(parsed);
            String matchDateStr = parsed.matchDate() != null ? parsed.matchDate().toString() : null;
            List<String> teams = List.of(parsed.teamA(), parsed.teamB());
            String numericKey = identity.cricsheetMatchId() != null
                    ? identity.cricsheetMatchId()
                    : identity.numericPrefixCandidate();
            String naturalKey = buildNaturalMatchKey(parsed);
            String secondaryNaturalKey = naturalKey == null ? buildSecondaryNaturalMatchKeyWithoutNumber(parsed) : null;
            String effectiveNaturalKey = naturalKey != null ? naturalKey : secondaryNaturalKey;
            MatchIdCandidates candidates = new MatchIdCandidates(
                    identity.externalMatchId(),
                    identity.cricsheetMatchId(),
                    identity.numericPrefixCandidate(),
                    effectiveNaturalKey
            );

            Set<String> flags = detectUnusualFlags(parsed);
            for (String flag : flags) {
                unusualCounts.merge(flag, 1, Integer::sum);
                unusualSamples.computeIfAbsent(flag, k -> new TreeSet<>()).add(raw.normalizedFilename());
            }
            List<String> sortedFlags = List.copyOf(flags);

            // Check duplicate canonical identity & changed-payload conflicts
            DuplicateIdentityRecord dup = checkDuplicateIdentity(
                    raw.normalizedFilename(),
                    raw.entrySha256(),
                    canonicalSha,
                    numericKey,
                    effectiveNaturalKey,
                    naturalKey == null,
                    seenCanonicalIds,
                    seenNaturalKeys,
                    seenCanonicalHashes
            );
            if (dup != null) {
                duplicates.add(dup);
                seenFilenames.put(filenameKey, new SeenEntry(raw.normalizedFilename(), raw.entrySha256(), canonicalSha));
                String reason = dup.hashConflict()
                        ? "Duplicate canonical identity (" + dup.matchKey() + ") with changed payload hash"
                        : "Duplicate canonical identity (" + dup.matchKey() + ") matching " + dup.matchedSourceFilename();
                recordEntry(
                        manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                        new ManifestEntry(
                                raw.normalizedFilename(), raw.entrySha256(), canonicalSha,
                                bucket, matchDateStr, teams, candidates,
                                RecordStatus.DUPLICATE.name(), false, List.of(reason), sortedFlags
                        )
                );
                continue;
            }

            // Register accepted identity into in-memory registries
            SeenEntry currentSeen = new SeenEntry(raw.normalizedFilename(), raw.entrySha256(), canonicalSha, numericKey);
            seenFilenames.put(filenameKey, currentSeen);
            if (numericKey != null) {
                seenCanonicalIds.put(numericKey, currentSeen);
            }
            if (effectiveNaturalKey != null) {
                seenNaturalKeys.put(effectiveNaturalKey, currentSeen);
            }
            seenCanonicalHashes.put(canonicalSha, currentSeen);

            // Evaluate pre-flight guards BEFORE MatchEngine replay so unsupported D/L, revised-overs,
            // non-6-ball, missing-date, and scoring-critical info.missing matches are deterministically
            // quarantined as UNSUPPORTED_EVENT and can never fail mid-replay as CRITICAL_MISMATCH.
            List<String> metadataWarnings = adapter.extractNonScoringMissingWarnings(parsed);
            for (String w : metadataWarnings) {
                metadataWarningCounts.merge(w, 1, Integer::sum);
            }
            List<String> preFlightReasons = adapter.evaluatePreFlightGuards(parsed, bucket);
            ReconciliationResult rec;
            if (!preFlightReasons.isEmpty()) {
                rec = ReconciliationResult.of(
                        RecordStatus.UNSUPPORTED_EVENT, bucket, false, preFlightReasons, List.of()
                );
            } else {
                // Dry-run MatchEngine replay in memory (no DB writes)
                try {
                    MatchState replayed = dryRunReplay(deterministicMatchId, parsed);
                    rec = adapter.reconcileWithReplayedState(parsed, replayed);
                } catch (UnsupportedCricketRuleException ex) {
                    rec = ReconciliationResult.of(
                            RecordStatus.UNSUPPORTED_EVENT, bucket, false,
                            List.of(safeMessage(ex, "Unsupported cricket rule during replay")), List.of()
                    );
                } catch (InvalidMatchStateException ex) {
                    rec = ReconciliationResult.of(
                            RecordStatus.CRITICAL_MISMATCH, bucket, false,
                            List.of(safeMessage(ex, "Invalid match state during replay")), List.of()
                    );
                } catch (RuntimeException ex) {
                    rec = ReconciliationResult.of(
                            RecordStatus.CRITICAL_MISMATCH, bucket, false,
                            List.of(safeMessage(ex, "Unexpected replay error")), List.of()
                    );
                }
            }

            boolean mlEligible = CricsheetReconciliationAdapter.isMlEligibleWin(parsed, rec.curatedBucket(), rec.status());
            if (mlEligible) {
                mlEligibleByFormat.merge(rec.curatedBucket(), 1, Integer::sum);
            }
            List<String> sortedReasons = new ArrayList<>(rec.reasons());
            sortedReasons.sort(String::compareTo);

            recordEntry(
                    manifestEntries, overallCounts, bucketCounts, quarantineBreakdown,
                    new ManifestEntry(
                            raw.normalizedFilename(), raw.entrySha256(), canonicalSha,
                            rec.curatedBucket(), matchDateStr, teams, candidates,
                            rec.status().name(), mlEligible, List.copyOf(sortedReasons), sortedFlags,
                            metadataWarnings
                    )
            );
        }

        String archiveStatus = archiveErrors.isEmpty() ? "VALID" : "VALIDATION_ERRORS";
        ArchiveManifest manifest = createManifest(
                archiveName,
                archiveSizeBytes,
                archiveSha256,
                archiveStatus,
                rawEntries.size(),
                nonJsonCount,
                totalDecompressedBytes,
                List.copyOf(archiveErrors),
                List.copyOf(manifestEntries),
                resolvedMetadata
        );
        Map<String, List<String>> sampleLists = new TreeMap<>();
        for (Map.Entry<String, Set<String>> e : unusualSamples.entrySet()) {
            sampleLists.put(e.getKey(), e.getValue().stream().limit(MAX_SAMPLE_FILENAMES).toList());
        }
        ArchiveQualityReport report = buildQualityReport(
                manifest, overallCounts, bucketCounts, mlEligibleByFormat, quarantineBreakdown,
                duplicates, unusualCounts, sampleLists, metadataWarningCounts, resolvedMetadata
        );
        return new ValidationResult(manifest, report);
    }

    private DuplicateIdentityRecord checkDuplicateIdentity(
            String filename,
            String entrySha,
            String canonicalSha,
            String numericKey,
            String naturalKey,
            boolean isSecondaryNaturalKey,
            Map<String, SeenEntry> seenCanonicalIds,
            Map<String, SeenEntry> seenNaturalKeys,
            Map<String, SeenEntry> seenCanonicalHashes
    ) {
        if (numericKey != null && seenCanonicalIds.containsKey(numericKey)) {
            SeenEntry prior = seenCanonicalIds.get(numericKey);
            boolean conflict = !canonicalSha.equals(prior.canonicalSha256());
            return new DuplicateIdentityRecord(
                    filename, prior.sourceFilename(), numericKey,
                    conflict ? "CHANGED_PAYLOAD_CONFLICT" : "CANONICAL_ID_DUPLICATE", conflict
            );
        }
        if (naturalKey != null && seenNaturalKeys.containsKey(naturalKey)) {
            SeenEntry prior = seenNaturalKeys.get(naturalKey);
            boolean distinctOfficialIds = isSecondaryNaturalKey
                    && numericKey != null
                    && prior.numericKey() != null
                    && !numericKey.equals(prior.numericKey());
            if (!distinctOfficialIds) {
                boolean conflict = !canonicalSha.equals(prior.canonicalSha256());
                return new DuplicateIdentityRecord(
                        filename, prior.sourceFilename(), naturalKey,
                        conflict ? "CHANGED_PAYLOAD_CONFLICT" : "NATURAL_KEY_DUPLICATE", conflict
                );
            }
        }
        if (seenCanonicalHashes.containsKey(canonicalSha)) {
            SeenEntry prior = seenCanonicalHashes.get(canonicalSha);
            return new DuplicateIdentityRecord(
                    filename, prior.sourceFilename(), canonicalSha.substring(0, 16),
                    "CONTENT_DUPLICATE", false
            );
        }
        return null;
    }

    private record SeenEntry(String sourceFilename, String entrySha256, String canonicalSha256, String numericKey) {
        SeenEntry(String sourceFilename, String entrySha256, String canonicalSha256) {
            this(sourceFilename, entrySha256, canonicalSha256, null);
        }
    }

    private void recordEntry(
            List<ManifestEntry> entries,
            FormatBucketCounts overall,
            Map<String, FormatBucketCounts> byBucket,
            Map<String, Integer> quarantineBreakdown,
            ManifestEntry entry
    ) {
        entries.add(entry);
        RecordStatus status = RecordStatus.valueOf(entry.validationResult());
        overall.record(status);
        String key = CricsheetReconciliationAdapter.TRACKED_BUCKETS.contains(entry.formatClassification())
                ? entry.formatClassification()
                : CricsheetReconciliationAdapter.UNKNOWN_FORMAT;
        byBucket.computeIfAbsent(key, k -> new FormatBucketCounts()).record(status);
        if (status == RecordStatus.UNSUPPORTED_EVENT || status == RecordStatus.CRITICAL_MISMATCH || status == RecordStatus.EXCLUDED) {
            String reasonKey = entry.quarantineReasons().isEmpty()
                    ? status.name()
                    : status.name() + ": " + categorizeReason(entry.quarantineReasons().get(0));
            quarantineBreakdown.merge(reasonKey, 1, Integer::sum);
        }
    }

    static String categorizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "other";
        }
        String r = reason.toLowerCase(Locale.ROOT);
        if (r.contains("balls_per_over")) return "non_six_ball_overs";
        if (r.contains("adjusted-method") || r.contains("revised target")) return "dl_or_revised_overs";
        if (r.contains("no_result")) return "no_result";
        if (r.contains("zero-delivery") || r.contains("zero regulation")) return "zero_deliveries";
        if (r.contains("missing info.dates") || r.contains("invalid info.dates")
                || r.contains("missing date") || r.contains("invalid date")) return "missing_or_invalid_date";
        if (r.contains("info.missing")) return "info_missing_metadata";
        if (r.contains("penalty_runs")) return "innings_penalty_runs";
        if (r.contains("absent_hurt")) return "absent_hurt";
        if (r.contains("replacements")) return "replacements";
        if (r.contains("non_boundary")) return "non_boundary_runs";
        if (r.contains("super over")) return "super_over";
        if (r.contains("malformed json") || r.contains("invalid json")) return "invalid_json";
        if (r.contains("utf-8")) return "invalid_utf8";
        if (r.contains("identity")) return "invalid_identity";
        if (r.contains("women")) return "womens_cricket";
        if (r.contains("domestic")) return "domestic_t20";
        if (r.contains("odm")) return "odm";
        if (r.contains("test")) return "test_or_mdm";
        if (r.contains("missing 'info'") || r.contains("info.teams")) return "missing_metadata";
        if (r.contains("mismatch")) return "reconciliation_mismatch";
        return "other";
    }

    private static Set<String> detectUnusualFlags(ParsedCricsheetMatch parsed) {
        Set<String> flags = new TreeSet<>();
        CricsheetMetadata meta = parsed.metadata();
        if (parsed.events() == null || parsed.events().isEmpty()) {
            flags.add("ZERO_DELIVERIES");
        }
        if (meta != null) {
            if (meta.ballsPerOver() != null && meta.ballsPerOver() != 6) {
                flags.add("NON_SIX_BALL_OVERS");
            }
            if (meta.invalidDateFlagged() || (parsed.matchDate() == null && parsed.events() != null && !parsed.events().isEmpty())) {
                flags.add("MISSING_OR_INVALID_DATE");
            }
            if (meta.missingDataFlagged()) {
                flags.add("INFO_MISSING");
            }
            if (meta.outcomeMethod() != null && !meta.outcomeMethod().isBlank()) {
                flags.add("DL_OR_ADJUSTED_METHOD");
            }
        }
        if (parsed.format() != MatchFormat.TEST && parsed.inningsMetadata() != null && parsed.oversPerInnings() != null) {
            for (ParsedInningsMeta im : parsed.inningsMetadata()) {
                if (!im.isSuperOver() && im.targetOvers() != null
                        && (!Double.isFinite(im.targetOvers()) || Math.abs(im.targetOvers() - parsed.oversPerInnings()) > 1e-9)) {
                    flags.add("SHORTENED_OR_REVISED_OVERS");
                }
            }
        }
        if ((parsed.superOverDeliveries() != null && !parsed.superOverDeliveries().isEmpty())
                || (parsed.superOverInningsMetadata() != null && !parsed.superOverInningsMetadata().isEmpty())) {
            flags.add("SUPER_OVER");
        }
        if (parsed.rawInningsSummaries() != null) {
            for (RawInningsSummary raw : parsed.rawInningsSummaries().values()) {
                if (raw.absentHurtCount() > 0) flags.add("ABSENT_HURT");
                if (raw.hasReplacements()) flags.add("REPLACEMENTS");
                if (raw.hasNonBoundaryRuns()) flags.add("NON_BOUNDARY_RUNS");
                if (raw.hasInningsPenaltyRuns()) flags.add("PENALTY_RUNS");
            }
        }
        if (parsed.events() != null) {
            for (BallEvent ev : parsed.events()) {
                if (ev.wicket() && ev.dismissalType() != null && !ev.dismissalType().countsAsTeamWicket()) {
                    flags.add("RETIRED_HURT");
                    break;
                }
            }
        }
        return flags;
    }

    private MatchState dryRunReplay(UUID matchId, ParsedCricsheetMatch parsed) {
        MatchState state = parsed.format() == MatchFormat.TEST
                ? MatchState.initialTest(matchId, parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(), parsed.daysScheduled())
                : MatchState.initialLimitedOvers(
                matchId, parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(),
                parsed.oversPerInnings() != null ? parsed.oversPerInnings() : 20,
                parsed.format()
        );
        if (parsed.events() == null) {
            return state;
        }
        for (BallEvent ev : parsed.events()) {
            if (state.format() != MatchFormat.TEST && ev.inningsNumber() == 2 && state.currentInningsNumber() == 1) {
                ParsedInningsMeta inn2Meta = parsed.inningsMetadata().stream()
                        .filter(m -> m.inningsNumber() == 2).findFirst().orElse(null);
                Integer adjTarget = inn2Meta != null ? inn2Meta.targetRuns() : null;
                state = matchEngine.concludeLimitedOversInnings(state, adjTarget);
            }
            if (state.format() == MatchFormat.TEST && ev.inningsNumber() > state.currentInningsNumber()) {
                int curr = state.currentInningsNumber();
                ParsedInningsMeta prevMeta = parsed.inningsMetadata().stream()
                        .filter(m -> m.inningsNumber() == curr).findFirst().orElse(null);
                if (prevMeta != null && prevMeta.declared() && state.currentInnings().status() != InningsStatus.COMPLETED) {
                    state = matchEngine.declareInnings(state, false);
                }
            }
            if (state.format() == MatchFormat.TEST && ev.inningsNumber() == 3 && !state.followOnEnforced()) {
                ParsedInningsMeta inn3 = parsed.inningsMetadata().stream()
                        .filter(m -> m.inningsNumber() == 3).findFirst().orElse(null);
                if (inn3 != null && inn3.followOn()) {
                    state = matchEngine.enforceFollowOn(state);
                }
            }
            state = matchEngine.apply(state, ev);
        }
        if (state.status() != MatchStatus.COMPLETED) {
            if (parsed.outcomeType() == MatchOutcomeType.DRAW && state.format() == MatchFormat.TEST) {
                state = matchEngine.concludeAsDraw(state, parsed.resultSummary());
            } else if (parsed.outcomeType() == MatchOutcomeType.NO_RESULT) {
                state = matchEngine.concludeNoResult(state, parsed.resultSummary());
            }
        }
        return state;
    }

    private ArchiveQualityReport buildQualityReport(
            ArchiveManifest manifest,
            FormatBucketCounts overall,
            Map<String, FormatBucketCounts> byBucket,
            Map<String, Integer> mlEligibleByFormat,
            Map<String, Integer> quarantineBreakdown,
            List<DuplicateIdentityRecord> duplicates,
            Map<String, Integer> unusualCounts,
            Map<String, List<String>> unusualSamples,
            Map<String, Integer> metadataWarningCounts,
            RunMetadata runMetadata
    ) {
        int overallEligible = overall.getEligibleMatches();
        Double overallRate = computeRate(overall.getReconciledMatches(), overallEligible);

        Map<String, FormatQualitySummary> formatMetrics = new TreeMap<>();
        for (Map.Entry<String, FormatBucketCounts> e : byBucket.entrySet()) {
            FormatBucketCounts c = e.getValue();
            int elig = c.getEligibleMatches();
            formatMetrics.put(e.getKey(), new FormatQualitySummary(
                    c.getTotalArchiveFiles(),
                    c.getReconciledMatches(),
                    c.getExcludedRecords(),
                    c.getDuplicateRecords(),
                    c.getUnsupportedEventQuarantined(),
                    c.getCriticalMismatches(),
                    elig,
                    computeRate(c.getReconciledMatches(), elig),
                    mlEligibleByFormat.getOrDefault(e.getKey(), 0)
            ));
        }

        int mlEligibleTotal = mlEligibleByFormat.values().stream().mapToInt(Integer::intValue).sum();
        int persistedIfIngested = overall.getReconciledMatches() + overall.getExcludedRecords();
        DatasetEligibilityReport eligibility = new DatasetEligibilityReport(
                manifest.entryCount(),
                persistedIfIngested,
                overall.getReconciledMatches(),
                overall.getExcludedRecords(),
                overall.getDuplicateRecords(),
                overall.getUnsupportedEventQuarantined(),
                overall.getCriticalMismatches(),
                mlEligibleTotal,
                Map.copyOf(mlEligibleByFormat),
                manifest.entryCount() - mlEligibleTotal
        );

        List<String> blockers = new ArrayList<>();
        if (!"VALID".equals(manifest.archiveStatus())) {
            blockers.add("Archive status is " + manifest.archiveStatus());
        }
        if (overallEligible == 0) {
            blockers.add("No eligible matches found in archive");
        }
        if (overall.getCriticalMismatches() > 0) {
            blockers.add("Contains " + overall.getCriticalMismatches() + " critical mismatch(es)");
        }
        if (overallRate != null && overallRate < PHASE_24D_MIN_RECONCILIATION_RATE) {
            blockers.add("Overall reconciliation rate " + overallRate + " is below threshold " + PHASE_24D_MIN_RECONCILIATION_RATE);
        }
        long conflictCount = duplicates.stream().filter(DuplicateIdentityRecord::hashConflict).count();
        if (conflictCount > 0) {
            blockers.add("Contains " + conflictCount + " changed-payload duplicate conflict(s)");
        }
        String decision = !"VALID".equals(manifest.archiveStatus()) || overallEligible == 0
                ? "BLOCKED"
                : (blockers.isEmpty() ? "READY_FOR_PHASE_24D_REVIEW" : "REVIEW_REQUIRED");

        Phase24dApprovalSummary approval = new Phase24dApprovalSummary(
                decision,
                PHASE_24D_MIN_RECONCILIATION_RATE,
                overallRate,
                overallEligible,
                List.copyOf(blockers)
        );

        ArchiveQualityReport baseReport = new ArchiveQualityReport(
                REPORT_SCHEMA_VERSION,
                manifest.archiveName(),
                manifest.archiveSha256(),
                manifest.archiveStatus(),
                overallEligible,
                overallRate,
                formatMetrics,
                new TreeMap<>(quarantineBreakdown),
                List.copyOf(duplicates),
                new TreeMap<>(unusualCounts),
                new TreeMap<>(unusualSamples),
                new TreeMap<>(metadataWarningCounts),
                eligibility,
                approval,
                null,
                null
        );
        String detHash = sha256Bytes(toDeterministicJson(baseReport).getBytes(StandardCharsets.UTF_8));
        return new ArchiveQualityReport(
                REPORT_SCHEMA_VERSION,
                manifest.archiveName(),
                manifest.archiveSha256(),
                manifest.archiveStatus(),
                overallEligible,
                overallRate,
                formatMetrics,
                new TreeMap<>(quarantineBreakdown),
                List.copyOf(duplicates),
                new TreeMap<>(unusualCounts),
                new TreeMap<>(unusualSamples),
                new TreeMap<>(metadataWarningCounts),
                eligibility,
                approval,
                detHash,
                runMetadata
        );
    }

    private ArchiveManifest createManifest(
            String archiveName,
            long archiveSizeBytes,
            String archiveSha256,
            String archiveStatus,
            int entryCount,
            int nonJsonCount,
            long totalDecompressedBytes,
            List<String> archiveErrors,
            List<ManifestEntry> entries,
            RunMetadata runMetadata
    ) {
        ArchiveManifest base = new ArchiveManifest(
                MANIFEST_SCHEMA_VERSION,
                archiveName,
                "CRICSHEET_ZIP",
                archiveSizeBytes,
                archiveSha256,
                archiveStatus,
                entryCount,
                nonJsonCount,
                totalDecompressedBytes,
                archiveErrors,
                entries,
                null,
                null
        );
        String detHash = sha256Bytes(toDeterministicJson(base).getBytes(StandardCharsets.UTF_8));
        return new ArchiveManifest(
                MANIFEST_SCHEMA_VERSION,
                archiveName,
                "CRICSHEET_ZIP",
                archiveSizeBytes,
                archiveSha256,
                archiveStatus,
                entryCount,
                nonJsonCount,
                totalDecompressedBytes,
                archiveErrors,
                entries,
                detHash,
                runMetadata
        );
    }

    private static ArchiveManifest stripManifestRunMetadata(ArchiveManifest manifest) {
        return new ArchiveManifest(
                manifest.schemaVersion(),
                manifest.archiveName(),
                manifest.archiveFormat(),
                manifest.archiveSizeBytes(),
                manifest.archiveSha256(),
                manifest.archiveStatus(),
                manifest.entryCount(),
                manifest.nonJsonEntryCount(),
                manifest.totalDecompressedBytes(),
                manifest.archiveErrors(),
                manifest.entries(),
                manifest.deterministicContentSha256(),
                null
        );
    }

    private static ArchiveQualityReport stripReportRunMetadata(ArchiveQualityReport report) {
        return new ArchiveQualityReport(
                report.schemaVersion(),
                report.archiveName(),
                report.archiveSha256(),
                report.archiveStatus(),
                report.overallEligibleMatches(),
                report.overallReconciliationRate(),
                report.formatMetrics(),
                report.quarantineBreakdown(),
                report.duplicateIdentityReport(),
                report.unsupportedEventCounts(),
                report.unsupportedEventSamples(),
                report.metadataWarningCounts(),
                report.datasetEligibilityReport(),
                report.phase24dApprovalSummary(),
                report.deterministicContentSha256(),
                null
        );
    }

    private ValidationResult invalidArchiveResult(
            String archiveName,
            long sizeBytes,
            String sha256,
            String status,
            List<String> errors,
            RunMetadata runMetadata
    ) {
        ArchiveManifest manifest = createManifest(
                archiveName, sizeBytes, sha256, status, 0, 0, 0L, List.copyOf(errors), List.of(), runMetadata
        );
        ArchiveQualityReport report = buildQualityReport(
                manifest, new FormatBucketCounts(), new TreeMap<>(), new TreeMap<>(),
                new TreeMap<>(), List.of(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>(),
                runMetadata
        );
        return new ValidationResult(manifest, report);
    }

    private record ExtractOutcome(
            List<RawZipJsonEntry> jsonEntries,
            int nonJsonCount,
            long totalDecompressedBytes,
            List<String> errors
    ) {
    }

    private ExtractOutcome extractAndValidateZip(Path archivePath, long compressedArchiveBytes) throws IOException {
        List<RawZipJsonEntry> jsonEntries = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int nonJsonCount = 0;
        long cumulativeBytes = 0L;

        try (InputStream fis = Files.newInputStream(archivePath);
             BufferedInputStream bis = new BufferedInputStream(fis)) {
            bis.mark(4);
            byte[] sig = bis.readNBytes(4);
            if (sig.length < 4 || sig[0] != 0x50 || sig[1] != 0x4B
                    || ((sig[2] != 0x03 || sig[3] != 0x04)
                        && (sig[2] != 0x05 || sig[3] != 0x06)
                        && (sig[2] != 0x07 || sig[3] != 0x08))) {
                throw new IllegalArgumentException("Archive file does not have a valid ZIP signature");
            }
            bis.reset();

            // Validate Central Directory / EOCD integrity (ZipInputStream alone can silently ignore truncation).
            int centralDirCount;
            try (ZipFile zf = new ZipFile(archivePath.toFile(), StandardCharsets.UTF_8)) {
                centralDirCount = zf.size();
                if (centralDirCount > limits.maxEntries()) {
                    throw new IllegalArgumentException("Archive exceeds maxEntries limit of " + limits.maxEntries());
                }
            }

            try (ZipInputStream zis = new ZipInputStream(bis, StandardCharsets.UTF_8)) {
                ZipEntry entry;
                int inspected = 0;
                while ((entry = zis.getNextEntry()) != null) {
                    inspected++;
                    if (inspected > limits.maxEntries()) {
                        throw new IllegalArgumentException("Archive exceeds maxEntries limit of " + limits.maxEntries());
                    }
                    String safeName = validateArchivePath(entry.getName());
                    if (entry.isDirectory()) {
                        continue;
                    }
                    boolean isJson = safeName.toLowerCase(Locale.ROOT).endsWith(".json");
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    long entryBytes = 0L;
                    int read;
                    while ((read = zis.read(buf)) != -1) {
                        entryBytes += read;
                        if (isJson && entryBytes > limits.maxEntryBytes()) {
                            throw new IllegalArgumentException(
                                    "Archive entry exceeds maxEntryBytes (" + limits.maxEntryBytes() + "): " + safeName
                            );
                        }
                        cumulativeBytes += read;
                        if (cumulativeBytes > limits.maxCumulativeDecompressedBytes()) {
                            throw new IllegalArgumentException(
                                    "Archive exceeds maxCumulativeDecompressedBytes (" + limits.maxCumulativeDecompressedBytes() + ")"
                            );
                        }
                        if (isJson) {
                            baos.write(buf, 0, read);
                        }
                    }
                    long entryCompressedSize = entry.getCompressedSize();
                    if (entryBytes > MIN_BYTES_FOR_RATIO_CHECK && entryCompressedSize > 0
                            && ((double) entryBytes / (double) entryCompressedSize) > limits.maxCompressionRatio()) {
                        throw new IllegalArgumentException("Archive entry exceeds safe compression ratio (potential zip bomb): " + safeName);
                    }
                    if (cumulativeBytes > MIN_BYTES_FOR_RATIO_CHECK && compressedArchiveBytes > 0
                            && ((double) cumulativeBytes / (double) compressedArchiveBytes) > limits.maxCompressionRatio()) {
                        throw new IllegalArgumentException("Archive exceeds safe cumulative compression ratio (potential zip bomb)");
                    }

                    if (!isJson) {
                        nonJsonCount++;
                        continue;
                    }
                    byte[] rawBytes = baos.toByteArray();
                    jsonEntries.add(new RawZipJsonEntry(safeName, sha256Bytes(rawBytes), rawBytes));
                }
                if (inspected != centralDirCount) {
                    throw new IllegalArgumentException(
                            "ZIP Central Directory entry count (" + centralDirCount
                                    + ") does not match streamed entry count (" + inspected + ")"
                    );
                }
            }
        } catch (ZipException | EOFException ex) {
            throw new IllegalArgumentException("Malformed, truncated, or unsupported encrypted ZIP archive", ex);
        }
        return new ExtractOutcome(jsonEntries, nonJsonCount, cumulativeBytes, errors);
    }

    static String validateArchivePath(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new IllegalArgumentException("Archive contains an empty entry name");
        }
        for (int i = 0; i < rawName.length(); i++) {
            if (rawName.charAt(i) < 0x20 || rawName.charAt(i) == 0x7F) {
                throw new IllegalArgumentException("Archive entry contains unsafe control character");
            }
        }
        if (rawName.contains("\\")) {
            throw new IllegalArgumentException("Archive entry contains disallowed backslash path separator: " + rawName);
        }
        if (rawName.startsWith("/") || DRIVE_PREFIX_PATTERN.matcher(rawName).matches()) {
            throw new IllegalArgumentException("Archive entry uses disallowed absolute path: " + rawName);
        }
        for (String segment : rawName.split("/")) {
            if ("..".equals(segment)) {
                throw new IllegalArgumentException("Archive entry contains path traversal segment '..': " + rawName);
            }
        }
        return rawName.trim();
    }

    private static String decodeStrictUtf8(byte[] bytes, String sourceName) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            String decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString();
            if (!decoded.isEmpty() && decoded.charAt(0) == '\uFEFF') {
                return decoded.substring(1);
            }
            return decoded;
        } catch (CharacterCodingException ex) {
            throw new IllegalArgumentException("Archive entry contains invalid UTF-8 bytes: " + sourceName, ex);
        }
    }

    private static String buildNaturalMatchKey(ParsedCricsheetMatch parsed) {
        if (parsed == null || parsed.matchDate() == null || parsed.format() == null
                || parsed.teamA() == null || parsed.teamB() == null
                || parsed.matchNumber() == null || parsed.matchNumber().isBlank()) {
            return null;
        }
        String t1 = parsed.teamA().trim().toLowerCase(Locale.ROOT);
        String t2 = parsed.teamB().trim().toLowerCase(Locale.ROOT);
        String first = t1.compareTo(t2) <= 0 ? t1 : t2;
        String second = t1.compareTo(t2) <= 0 ? t2 : t1;
        return parsed.matchDate() + "|" + parsed.format().name() + "|" + first + "|" + second + "|"
                + parsed.matchNumber().trim().toLowerCase(Locale.ROOT);
    }

    private static String buildSecondaryNaturalMatchKeyWithoutNumber(ParsedCricsheetMatch parsed) {
        if (parsed == null || parsed.matchDate() == null || parsed.format() == null
                || parsed.teamA() == null || parsed.teamB() == null
                || parsed.battingFirstTeam() == null || parsed.battingFirstTeam().isBlank()) {
            return null;
        }
        String t1 = parsed.teamA().trim().toLowerCase(Locale.ROOT);
        String t2 = parsed.teamB().trim().toLowerCase(Locale.ROOT);
        String first = t1.compareTo(t2) <= 0 ? t1 : t2;
        String second = t1.compareTo(t2) <= 0 ? t2 : t1;
        String comp = parsed.competition() != null ? parsed.competition().trim().toLowerCase(Locale.ROOT) : "";
        String season = parsed.season() != null ? parsed.season().trim().toLowerCase(Locale.ROOT) : "";
        String batFirst = parsed.battingFirstTeam().trim().toLowerCase(Locale.ROOT);
        return "NONUM|" + parsed.matchDate() + "|" + parsed.format().name() + "|" + first + "|" + second
                + "|" + comp + "|" + season + "|" + batFirst;
    }

    private static Double computeRate(int reconciled, int eligible) {
        if (eligible <= 0) {
            return null;
        }
        return BigDecimal.valueOf((double) reconciled / (double) eligible)
                .setScale(6, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private static String sha256File(Path path) throws IOException {
        MessageDigest md = newSha256();
        try (InputStream in = Files.newInputStream(path);
             DigestInputStream dis = new DigestInputStream(in, md)) {
            byte[] buf = new byte[8192];
            while (dis.read(buf) != -1) {
                // digest updated via stream
            }
        }
        return HexFormat.of().formatHex(md.digest());
    }

    private static String sha256Bytes(byte[] bytes) {
        return HexFormat.of().formatHex(newSha256().digest(bytes));
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String safeMessage(Exception ex, String fallback) {
        String msg = ex.getMessage();
        return (msg == null || msg.isBlank()) ? fallback : msg;
    }

    private static String toDeterministicJson(Object value) {
        try {
            ObjectMapper om = new ObjectMapper()
                    .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                    .enable(SerializationFeature.INDENT_OUTPUT);
            return om.writeValueAsString(value) + "\n";
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to serialize offline harness artifact", ex);
        }
    }
}
