package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.InvalidMatchStateException;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.crickbro.historical.CricsheetReconciliationAdapter.QualityReport;
import com.crickbro.historical.CricsheetReconciliationAdapter.ReconciliationResult;
import com.crickbro.historical.CricsheetReconciliationAdapter.RecordStatus;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.CricsheetParser.CanonicalMatchIdentity;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.CricsheetParser.ParsedSuperOverEvent;
import com.crickbro.service.MatchService;
import com.crickbro.service.ReplayService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.PersistenceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

@Service
public class HistoricalIngestionService {

    private static final Logger log = LoggerFactory.getLogger(HistoricalIngestionService.class);

    public static final int MAX_ENTRIES_PER_BATCH = 250;
    public static final int MAX_ZIP_ENTRIES_INSPECTED = 500;
    public static final long MAX_JSON_BYTES = 5L * 1024 * 1024;
    public static final long MAX_COMPRESSED_UPLOAD_BYTES = 25L * 1024 * 1024;
    public static final long MAX_CUMULATIVE_DECOMPRESSED_BYTES = 50L * 1024 * 1024;
    private static final double MAX_COMPRESSION_RATIO = 100.0d;
    private static final long MIN_BYTES_FOR_RATIO_CHECK = 64L * 1024;
    private static final long MAX_README_BYTES = 64L * 1024;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 4000;
    private static final int MAX_EXTERNAL_MATCH_ID_LENGTH = 120;
    private static final Duration STALE_RUNNING_JOB_THRESHOLD = Duration.ofMinutes(30);
    private static final Duration DEFAULT_HEARTBEAT_INTERVAL = Duration.ofSeconds(60);
    private static final Pattern DRIVE_PREFIX_PATTERN = Pattern.compile("^[A-Za-z]:.*");

    private final CricsheetParser cricsheetParser;
    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallEventRepository ballEventRepository;
    private final MatchService matchService;
    private final ReplayService replayService;
    private final MatchEngine matchEngine;
    private final MatchAnalyticsSyncService analyticsSyncService;
    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final HistoricalIngestionAuthorizationService authorizationService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final CricsheetReconciliationAdapter reconciliationAdapter = new CricsheetReconciliationAdapter();
    private final Duration staleRunningJobThreshold;
    private final Duration heartbeatInterval;
    private final BiConsumer<UUID, OffsetDateTime> heartbeatListener;
    private final ScheduledExecutorService heartbeatExecutor;

    public HistoricalIngestionService(
            CricsheetParser cricsheetParser,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchService matchService,
            ReplayService replayService,
            MatchEngine matchEngine,
            MatchAnalyticsSyncService analyticsSyncService,
            org.springframework.transaction.PlatformTransactionManager txManager
    ) {
        this(cricsheetParser, matchRepository, inningsRepository, ballEventRepository,
                matchService, replayService, matchEngine, analyticsSyncService, txManager, null, null, null);
    }

    public HistoricalIngestionService(
            CricsheetParser cricsheetParser,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchService matchService,
            ReplayService replayService,
            MatchEngine matchEngine,
            MatchAnalyticsSyncService analyticsSyncService,
            org.springframework.transaction.PlatformTransactionManager txManager,
            JdbcTemplate jdbcTemplate
    ) {
        this(cricsheetParser, matchRepository, inningsRepository, ballEventRepository,
                matchService, replayService, matchEngine, analyticsSyncService, txManager, jdbcTemplate, null, null);
    }

    @Autowired
    public HistoricalIngestionService(
            CricsheetParser cricsheetParser,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchService matchService,
            ReplayService replayService,
            MatchEngine matchEngine,
            MatchAnalyticsSyncService analyticsSyncService,
            org.springframework.transaction.PlatformTransactionManager txManager,
            @Autowired(required = false) JdbcTemplate jdbcTemplate,
            @Autowired(required = false) HistoricalIngestionAuthorizationService authorizationService,
            @Autowired(required = false) ObjectMapper objectMapper
    ) {
        this(cricsheetParser, matchRepository, inningsRepository, ballEventRepository,
                matchService, replayService, matchEngine, analyticsSyncService, txManager,
                jdbcTemplate, authorizationService, objectMapper,
                Clock.systemUTC(), STALE_RUNNING_JOB_THRESHOLD, DEFAULT_HEARTBEAT_INTERVAL, null);
    }

    HistoricalIngestionService(
            CricsheetParser cricsheetParser,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchService matchService,
            ReplayService replayService,
            MatchEngine matchEngine,
            MatchAnalyticsSyncService analyticsSyncService,
            org.springframework.transaction.PlatformTransactionManager txManager,
            JdbcTemplate jdbcTemplate,
            HistoricalIngestionAuthorizationService authorizationService,
            ObjectMapper objectMapper,
            Clock clock,
            Duration staleRunningJobThreshold,
            Duration heartbeatInterval,
            BiConsumer<UUID, OffsetDateTime> heartbeatListener
    ) {
        this.cricsheetParser = cricsheetParser;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.matchService = matchService;
        this.replayService = replayService;
        this.matchEngine = matchEngine;
        this.analyticsSyncService = analyticsSyncService;
        this.transactionTemplate = new TransactionTemplate(txManager);
        this.jdbcTemplate = jdbcTemplate;
        this.authorizationService = authorizationService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.staleRunningJobThreshold = staleRunningJobThreshold != null ? staleRunningJobThreshold : STALE_RUNNING_JOB_THRESHOLD;
        this.heartbeatInterval = heartbeatInterval != null ? heartbeatInterval : DEFAULT_HEARTBEAT_INTERVAL;
        this.heartbeatListener = heartbeatListener;
        this.heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "crickbro-ingestion-heartbeat");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    public void shutdown() {
        heartbeatExecutor.shutdownNow();
    }

    public BatchImportResponse importFiles(MultipartFile[] files) throws IOException {
        UUID operatorId = authorizationService != null
                ? authorizationService.requireAuthorizedOperator()
                : CurrentUserContext.requireCurrentUserId();

        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("At least one Cricsheet .json or .zip file is required");
        }

        List<ImportEntry> entries = new ArrayList<>();
        long totalCompressedBytes = 0L;
        long[] cumulativeDecompressedBytes = new long[]{0L};
        int[] cumulativeInspectedEntries = new int[]{0};

        for (MultipartFile file : files) {
            if (file == null) {
                continue;
            }
            String rawName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.json";
            String safeName = validateArchivePath(rawName, false);
            String lower = safeName.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".zip") && !lower.endsWith(".json")) {
                throw new IllegalArgumentException("Unsupported upload file type (only .json or .zip allowed): " + safeName);
            }
            if (file.isEmpty()) {
                continue;
            }
            totalCompressedBytes += Math.max(0L, file.getSize());
            if (totalCompressedBytes > MAX_COMPRESSED_UPLOAD_BYTES) {
                throw new IllegalArgumentException("Compressed batch upload exceeds 25MB limit");
            }

            if (lower.endsWith(".zip")) {
                extractZipEntries(file, entries, cumulativeDecompressedBytes, cumulativeInspectedEntries);
            } else {
                cumulativeInspectedEntries[0]++;
                if (cumulativeInspectedEntries[0] > MAX_ZIP_ENTRIES_INSPECTED) {
                    throw new IllegalArgumentException("Upload batch exceeds maximum of " + MAX_ZIP_ENTRIES_INSPECTED + " inspected entries");
                }
                if (file.getSize() > MAX_JSON_BYTES) {
                    throw new IllegalArgumentException("File exceeds 5MB limit: " + safeName);
                }
                byte[] bytes = file.getBytes();
                if (bytes.length > MAX_JSON_BYTES) {
                    throw new IllegalArgumentException("File exceeds 5MB limit: " + safeName);
                }
                cumulativeDecompressedBytes[0] += bytes.length;
                if (cumulativeDecompressedBytes[0] > MAX_CUMULATIVE_DECOMPRESSED_BYTES) {
                    throw new IllegalArgumentException("Cumulative uncompressed batch payload exceeds 50MB limit");
                }
                entries.add(new ImportEntry(safeName, decodeStrictUtf8(bytes, safeName)));
            }
            if (entries.size() > MAX_ENTRIES_PER_BATCH) {
                throw new IllegalArgumentException("Batch upload exceeds maximum of " + MAX_ENTRIES_PER_BATCH + " matches");
            }
        }

        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Uploaded archive contains no non-empty Cricsheet .json match files");
        }

        return importRawPayloadsInternal(entries, operatorId);
    }

    public BatchImportResponse importRawPayloads(List<ImportEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("At least one Cricsheet payload entry is required");
        }
        if (entries.size() > MAX_ENTRIES_PER_BATCH) {
            throw new IllegalArgumentException("Batch exceeds maximum of " + MAX_ENTRIES_PER_BATCH + " matches");
        }
        return importRawPayloadsInternal(entries, CurrentUserContext.currentUserId().orElse(null));
    }

    private BatchImportResponse importRawPayloadsInternal(List<ImportEntry> entries, UUID operatorId) {
        boolean outerTxActive = TransactionSynchronizationManager.isActualTransactionActive();
        UUID jobId = !outerTxActive ? createRunningJob(entries.size(), operatorId) : null;

        int imported = 0;
        int skippedDuplicates = 0;
        int failed = 0;
        int hashConflicts = 0;
        List<ImportedMatchSummary> importedMatches = new ArrayList<>();
        List<String> importedContentHashes = new ArrayList<>();
        List<String> skippedDuplicateHashes = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, Integer> formatsCount = new TreeMap<>();
        Map<String, Integer> competitionsCount = new TreeMap<>();
        Map<String, Integer> yearsCount = new TreeMap<>();
        QualityReport qualityReport = new QualityReport();

        try {
            try (HeartbeatLease ignored = startHeartbeatLease(jobId, operatorId)) {
                for (ImportEntry entry : entries) {
                    try {
                        SingleImportOutcome outcome = transactionTemplate.execute(
                                tx -> importSingleCanonicalMatch(entry.sourceName(), entry.jsonContent())
                        );
                        if (outcome != null) {
                            qualityReport.record(
                                    outcome.formatBucket(),
                                    outcome.recordStatus(),
                                    outcome.summary() != null ? outcome.summary().matchId() : null,
                                    outcome.hashConflict(),
                                    outcome.mlEligible(),
                                    outcome.reasons()
                            );
                            if (outcome.dataVersion() != null || !outcome.metadataWarnings().isEmpty()) {
                                qualityReport.recordProvenanceMetadata(
                                        outcome.dataVersion(),
                                        entry.sourceName(),
                                        outcome.summary() != null ? outcome.summary().matchId() : null,
                                        outcome.canonicalMatchKey(),
                                        outcome.metadataWarnings()
                                );
                            }
                            if (outcome.recordStatus() == RecordStatus.DUPLICATE) {
                                skippedDuplicates++;
                                if (outcome.payloadSha256() != null) {
                                    skippedDuplicateHashes.add(outcome.payloadSha256());
                                }
                                if (outcome.hashConflict()) {
                                    hashConflicts++;
                                    if (outcome.rejectionReason() != null) {
                                        errors.add(outcome.rejectionReason());
                                    }
                                }
                            } else if (outcome.summary() != null && (outcome.recordStatus() == RecordStatus.RECONCILED || outcome.recordStatus() == RecordStatus.EXCLUDED)) {
                                imported++;
                                if (outcome.recordStatus() == RecordStatus.EXCLUDED && outcome.rejectionReason() != null) {
                                    log.info("{}", outcome.rejectionReason());
                                }
                                importedContentHashes.add(outcome.payloadSha256() != null
                                        ? outcome.payloadSha256()
                                        : CricsheetParser.computeSha256(entry.jsonContent()));
                                ImportedMatchSummary summary = outcome.summary();
                                importedMatches.add(summary);
                                if (summary.format() != null) {
                                    formatsCount.merge(summary.format().name(), 1, Integer::sum);
                                }
                                if (outcome.competition() != null && !outcome.competition().isBlank()) {
                                    competitionsCount.merge(outcome.competition(), 1, Integer::sum);
                                }
                                if (outcome.seasonYear() != null) {
                                    yearsCount.merge(String.valueOf(outcome.seasonYear()), 1, Integer::sum);
                                }
                            } else {
                                failed++;
                                if (outcome.rejectionReason() != null) {
                                    errors.add(outcome.rejectionReason());
                                }
                            }
                        }
                    } catch (Exception ex) {
                        if (isCanonicalIdentityUniqueViolation(ex)) {
                            skippedDuplicates++;
                            hashConflicts++;
                            String conflictMsg = entry.sourceName() + ": Duplicate canonical identity rejected by database uniqueness constraint";
                            errors.add(conflictMsg);
                            qualityReport.record(peekFormatBucket(entry.jsonContent()), RecordStatus.DUPLICATE, null, true);
                        } else {
                            failed++;
                            errors.add(sanitizeEntryError(entry.sourceName(), ex));
                            RecordStatus errStatus = (ex instanceof UnsupportedCricketRuleException
                                    || ex instanceof IllegalArgumentException)
                                    ? RecordStatus.UNSUPPORTED_EVENT
                                    : RecordStatus.CRITICAL_MISMATCH;
                            qualityReport.record(peekFormatBucket(entry.jsonContent()), errStatus);
                        }
                    }
                    if (jobId != null) {
                        renewJobHeartbeat(jobId, operatorId);
                    }
                }
            }

            String jobStatus = computeJobStatus(imported, failed, hashConflicts);
            BatchImportResponse draft = new BatchImportResponse(
                    jobId,
                    jobStatus,
                    imported,
                    skippedDuplicates,
                    failed,
                    List.copyOf(importedMatches),
                    List.copyOf(errors)
            );

            FinalizedJobResult finalized = finalizeDatasetVersionAndJob(
                    jobId,
                    entries,
                    importedContentHashes,
                    skippedDuplicateHashes,
                    draft,
                    operatorId,
                    formatsCount,
                    competitionsCount,
                    yearsCount,
                    qualityReport,
                    outerTxActive && failed > 0
            );

            return new BatchImportResponse(
                    finalized.jobId(),
                    finalized.jobStatus(),
                    imported,
                    skippedDuplicates,
                    failed,
                    List.copyOf(importedMatches),
                    List.copyOf(errors)
            );
        } catch (RuntimeException | Error ex) {
            failRunningJobIfUnfinished(jobId, imported, skippedDuplicates, "Unexpected ingestion interruption");
            throw ex;
        }
    }

    private UUID createRunningJob(int filesCount, UUID operatorId) {
        if (jdbcTemplate == null) {
            return null;
        }
        reconcileStaleRunningJobs(staleRunningJobThreshold);
        UUID jobId = UUID.randomUUID();
        String sourceLabel = authorizationService != null
                ? authorizationService.formatOperatorLabel(operatorId)
                : (operatorId != null ? "CRICSHEET:" + operatorId : "CRICSHEET");
        OffsetDateTime startedAt = OffsetDateTime.now(clock);
        transactionTemplate.executeWithoutResult(status -> jdbcTemplate.update(
                """
                INSERT INTO ingestion_jobs (id, dataset_version_id, status, source_name, files_processed, matches_ingested, matches_skipped, error_message, started_at, last_heartbeat_at, completed_at)
                VALUES (?, NULL, 'RUNNING', ?, ?, 0, 0, NULL, ?, ?, NULL)
                """,
                jobId,
                sourceLabel,
                filesCount,
                startedAt,
                startedAt
        ));
        return jobId;
    }

    private HeartbeatLease startHeartbeatLease(UUID jobId, UUID operatorId) {
        if (jdbcTemplate == null || jobId == null) {
            return HeartbeatLease.NOOP;
        }
        long intervalMs = Math.max(10L, heartbeatInterval.toMillis());
        AtomicBoolean active = new AtomicBoolean(true);
        Object lock = new Object();
        ScheduledFuture<?> future = heartbeatExecutor.scheduleWithFixedDelay(() -> {
            synchronized (lock) {
                if (!active.get()) {
                    return;
                }
                try {
                    boolean stillRunning = renewJobHeartbeat(jobId, operatorId);
                    if (!stillRunning) {
                        active.set(false);
                    }
                } catch (Exception ex) {
                    log.warn("Heartbeat renewal failed for ingestion job {}: {}", jobId, ex.getMessage());
                }
            }
        }, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
        return () -> {
            active.set(false);
            future.cancel(false);
            synchronized (lock) {
                // Ensure any in-flight heartbeat tick finishes before finalization/cleanup.
            }
        };
    }

    boolean renewJobHeartbeat(UUID jobId, UUID operatorId) {
        if (jdbcTemplate == null || jobId == null) {
            return false;
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Integer updated = CurrentUserContext.runAs(operatorId, () ->
                transactionTemplate.execute(status -> jdbcTemplate.update(
                        """
                        UPDATE ingestion_jobs
                        SET last_heartbeat_at = ?
                        WHERE id = ? AND status = 'RUNNING'
                        """,
                        now,
                        jobId
                ))
        );
        boolean renewed = updated != null && updated > 0;
        if (renewed && heartbeatListener != null) {
            heartbeatListener.accept(jobId, now);
        }
        return renewed;
    }

    int reconcileStaleRunningJobs(Duration threshold) {
        if (jdbcTemplate == null || threshold == null || threshold.isNegative()) {
            return 0;
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime cutoff = now.minus(threshold);
        Integer updated = transactionTemplate.execute(status -> jdbcTemplate.update(
                """
                UPDATE ingestion_jobs j
                SET status = 'FAILED',
                    error_message = COALESCE(NULLIF(j.error_message, ''), ?),
                    completed_at = COALESCE(j.completed_at, ?)
                FROM (
                    SELECT id
                    FROM ingestion_jobs
                    WHERE status = 'RUNNING'
                      AND COALESCE(last_heartbeat_at, started_at) < ?
                    ORDER BY id
                    FOR UPDATE SKIP LOCKED
                ) stale
                WHERE j.id = stale.id
                  AND j.status = 'RUNNING'
                  AND COALESCE(j.last_heartbeat_at, j.started_at) < ?
                """,
                "Ingestion job timed out before completion (stale RUNNING job reconciled)",
                now,
                cutoff,
                cutoff
        ));
        if (updated != null && updated > 0) {
            log.warn("Reconciled {} stale RUNNING ingestion job(s) older than {}", updated, threshold);
        }
        return updated != null ? updated : 0;
    }

    void failRunningJobIfUnfinished(UUID jobId, int imported, int skippedDuplicates, String reason) {
        if (jdbcTemplate == null || jobId == null) {
            return;
        }
        try {
            OffsetDateTime now = OffsetDateTime.now(clock);
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.update(
                    """
                    UPDATE ingestion_jobs
                    SET status = 'FAILED',
                        matches_ingested = ?,
                        matches_skipped = ?,
                        error_message = ?,
                        last_heartbeat_at = ?,
                        completed_at = ?
                    WHERE id = ? AND status = 'RUNNING'
                    """,
                    imported,
                    skippedDuplicates,
                    reason,
                    now,
                    now,
                    jobId
            ));
        } catch (Exception cleanupEx) {
            log.warn("Could not mark interrupted RUNNING ingestion job {} as FAILED", jobId, cleanupEx);
        }
    }

    FinalizedJobResult finalizeDatasetVersionAndJob(
            UUID existingJobId,
            List<ImportEntry> entries,
            List<String> importedContentHashes,
            BatchImportResponse response,
            UUID operatorId,
            Map<String, Integer> formatsCount,
            Map<String, Integer> competitionsCount,
            Map<String, Integer> yearsCount,
            QualityReport qualityReport,
            boolean skipDueToPoisonedOuterTx
    ) {
        return finalizeDatasetVersionAndJob(
                existingJobId, entries, importedContentHashes, List.of(), response, operatorId,
                formatsCount, competitionsCount, yearsCount, qualityReport, skipDueToPoisonedOuterTx
        );
    }

    FinalizedJobResult finalizeDatasetVersionAndJob(
            UUID existingJobId,
            List<ImportEntry> entries,
            List<String> importedContentHashes,
            List<String> skippedDuplicateHashes,
            BatchImportResponse response,
            UUID operatorId,
            Map<String, Integer> formatsCount,
            Map<String, Integer> competitionsCount,
            Map<String, Integer> yearsCount,
            QualityReport qualityReport,
            boolean skipDueToPoisonedOuterTx
    ) {
        if (jdbcTemplate == null || entries.isEmpty() || skipDueToPoisonedOuterTx) {
            return new FinalizedJobResult(existingJobId, response.jobStatus());
        }

        UUID finalJobId = existingJobId != null ? existingJobId : UUID.randomUUID();
        String boundedErrors = boundErrorMessage(response.errors());
        String sourceLabel = authorizationService != null
                ? authorizationService.formatOperatorLabel(operatorId)
                : (operatorId != null ? "CRICSHEET:" + operatorId : "CRICSHEET");
        OffsetDateTime now = OffsetDateTime.now(clock);

        FinalizedJobResult result = transactionTemplate.execute(status -> {
            if (existingJobId != null) {
                List<String> currentStatuses = jdbcTemplate.query(
                        "SELECT status FROM ingestion_jobs WHERE id = ? FOR UPDATE",
                        (rs, rowNum) -> rs.getString("status"),
                        existingJobId
                );
                if (currentStatuses.isEmpty()) {
                    return new FinalizedJobResult(finalJobId, "FAILED");
                }
                String currentStatus = currentStatuses.get(0);
                if (!"RUNNING".equals(currentStatus)) {
                    log.warn("Skipping finalization for ingestion job {} because current status is {} (expected RUNNING)",
                            existingJobId, currentStatus);
                    return new FinalizedJobResult(finalJobId, currentStatus);
                }
            }

            UUID resolvedDatasetId = null;
            int duplicateConflicts = qualityReport != null ? qualityReport.getDuplicateConflicts() : 0;
            String effectiveJobStatus = response.jobStatus();
            String effectiveErrors = boundedErrors;

            // Persist dataset_versions.coverage_json for every completed batch with imported, failed, or hash-conflict records
            // (including zero-imported FAILED batches), while keeping clean duplicate-only retries non-mutating.
            if (response.importedCount() > 0 || response.failedCount() > 0 || duplicateConflicts > 0) {
                StringBuilder manifestInput = new StringBuilder();
                List<String> sortedHashes = new ArrayList<>();
                if (!importedContentHashes.isEmpty()) {
                    sortedHashes.addAll(importedContentHashes);
                } else {
                    for (ImportEntry e : entries) {
                        sortedHashes.add(CricsheetParser.computeSha256(e.jsonContent()));
                    }
                }
                sortedHashes.sort(String::compareTo);
                for (String sha : sortedHashes) {
                    manifestInput.append(sha).append('|');
                }
                if (importedContentHashes.isEmpty()) {
                    manifestInput.append("rejected");
                }
                if ((response.failedCount() > 0 || duplicateConflicts > 0) && !importedContentHashes.isEmpty()) {
                    List<String> allEntryHashes = new ArrayList<>(entries.size());
                    for (ImportEntry e : entries) {
                        allEntryHashes.add(CricsheetParser.computeSha256(e.jsonContent()));
                    }
                    allEntryHashes.sort(String::compareTo);
                    manifestInput.append("partial:");
                    for (String sha : allEntryHashes) {
                        manifestInput.append(sha).append(',');
                    }
                }
                String manifestSha = CricsheetParser.computeSha256(manifestInput.toString());
                String tagPrefix = response.importedCount() > 0 ? "cricsheet-" : "cricsheet-rej-";
                String versionTag = tagPrefix + manifestSha.substring(0, 32);
                int totalEvents = response.importedMatches().stream().mapToInt(ImportedMatchSummary::deliveriesCount).sum();
                int totalSuperOverInnings = response.importedMatches().stream().mapToInt(ImportedMatchSummary::superOverInningsCount).sum();

                Map<String, Object> coverage = new LinkedHashMap<>();
                coverage.put("jobId", finalJobId.toString());
                coverage.put("jobStatus", response.jobStatus());
                coverage.put("matchesCount", response.importedCount());
                coverage.put("persistedMatchesCount", response.importedCount());
                coverage.put("eventsCount", totalEvents);
                coverage.put("superOverInningsCount", totalSuperOverInnings);
                coverage.put("formats", formatsCount);
                coverage.put("competitions", competitionsCount);
                coverage.put("years", yearsCount);
                if (qualityReport != null) {
                    coverage.putAll(qualityReport.toCoverageJsonMap());
                }

                String coverageJson = serializeCoverageJson(coverage);
                List<Map<String, Object>> existingRows = jdbcTemplate.queryForList(
                        "SELECT id, manifest_sha256, matches_count, ball_events_count FROM dataset_versions WHERE version_tag = ?",
                        versionTag
                );
                String targetTag = versionTag;
                boolean reuseExisting = false;
                if (!existingRows.isEmpty()) {
                    Map<String, Object> row = existingRows.get(0);
                    String existingSha = row.get("manifest_sha256") != null ? row.get("manifest_sha256").toString() : "";
                    int existingMatches = row.get("matches_count") instanceof Number n ? n.intValue() : -1;
                    int existingEvents = row.get("ball_events_count") instanceof Number n ? n.intValue() : -1;
                    if (manifestSha.equals(existingSha)
                            && response.importedCount() == existingMatches
                            && totalEvents == existingEvents) {
                        resolvedDatasetId = (UUID) row.get("id");
                        reuseExisting = true;
                    } else {
                        // Never silently retain stale or unrelated coverage metadata on version_tag conflict
                        targetTag = tagPrefix + manifestSha.substring(0, 24) + "-" + finalJobId.toString().substring(0, 8);
                        log.warn("dataset_versions tag conflict on {}; persisting disambiguated audit row {}", versionTag, targetTag);
                    }
                }
                if (!reuseExisting) {
                    UUID datasetId = UUID.randomUUID();
                    int inserted = jdbcTemplate.update(
                            """
                            INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, coverage_json, created_at)
                            VALUES (?, ?, 'CRICSHEET', ?, ?, ?, ?, ?, ?)
                            ON CONFLICT (version_tag) DO NOTHING
                            """,
                            datasetId, targetTag, manifestSha, response.importedCount(), totalEvents, totalSuperOverInnings, coverageJson, now
                    );
                    if (inserted == 1) {
                        resolvedDatasetId = datasetId;
                    } else {
                        Map<String, Object> raced = jdbcTemplate.queryForMap(
                                "SELECT id, manifest_sha256, matches_count, ball_events_count FROM dataset_versions WHERE version_tag = ?",
                                targetTag
                        );
                        String racedSha = raced.get("manifest_sha256") != null ? raced.get("manifest_sha256").toString() : "";
                        int racedMatches = raced.get("matches_count") instanceof Number n ? n.intValue() : -1;
                        int racedEvents = raced.get("ball_events_count") instanceof Number n ? n.intValue() : -1;
                        if (manifestSha.equals(racedSha)
                                && response.importedCount() == racedMatches
                                && totalEvents == racedEvents) {
                            resolvedDatasetId = (UUID) raced.get("id");
                        } else {
                            boolean disambigInserted = false;
                            for (int attempt = 0; attempt < 3; attempt++) {
                                String suffix = (attempt == 0 ? datasetId : UUID.randomUUID()).toString().substring(0, 12);
                                String disambigTag = tagPrefix + manifestSha.substring(0, 20) + "-" + suffix;
                                int disambigUpdated = jdbcTemplate.update(
                                        """
                                        INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, coverage_json, created_at)
                                        VALUES (?, ?, 'CRICSHEET', ?, ?, ?, ?, ?, ?)
                                        ON CONFLICT (version_tag) DO NOTHING
                                        """,
                                        datasetId, disambigTag, manifestSha, response.importedCount(), totalEvents, totalSuperOverInnings, coverageJson, now
                                );
                                if (disambigUpdated == 1) {
                                    resolvedDatasetId = datasetId;
                                    disambigInserted = true;
                                    break;
                                }
                            }
                            if (!disambigInserted) {
                                throw new IllegalStateException("Unable to persist disambiguated dataset_versions tag for manifest " + manifestSha);
                            }
                        }
                    }
                }
            } else if (response.importedCount() == 0 && response.skippedDuplicateCount() > 0
                    && response.failedCount() == 0 && duplicateConflicts == 0) {
                // Safe duplicate-only retry: link existing dataset_version without mutating coverage_json.
                List<String> sortedDupHashes = new ArrayList<>(entries.size());
                for (ImportEntry e : entries) {
                    sortedDupHashes.add(CricsheetParser.computeSha256(e.jsonContent()));
                }
                sortedDupHashes.sort(String::compareTo);
                StringBuilder dupInput = new StringBuilder();
                for (String sha : sortedDupHashes) {
                    dupInput.append(sha).append('|');
                }
                String dupManifestSha = CricsheetParser.computeSha256(dupInput.toString());
                String dupVersionTag = "cricsheet-" + dupManifestSha.substring(0, 32);
                List<UUID> existingIds = jdbcTemplate.query(
                        "SELECT id FROM dataset_versions WHERE version_tag = ?",
                        (rs, rowNum) -> rs.getObject("id", UUID.class),
                        dupVersionTag
                );
                if (existingIds.isEmpty()) {
                    // Fallback for legacy 12-char tags persisted before Phase 24-B round 2
                    String legacyTag = "cricsheet-" + dupManifestSha.substring(0, 12);
                    existingIds = jdbcTemplate.query(
                            "SELECT id FROM dataset_versions WHERE version_tag = ?",
                            (rs, rowNum) -> rs.getObject("id", UUID.class),
                            legacyTag
                    );
                }
                if (!existingIds.isEmpty()) {
                    resolvedDatasetId = existingIds.get(0);
                } else {
                    resolvedDatasetId = findContainingDatasetVersionForHashes(skippedDuplicateHashes);
                }
                if (resolvedDatasetId == null) {
                    effectiveJobStatus = "FAILED";
                    String linkageErr = "Duplicate-only retry could not be linked to an existing CRICSHEET dataset_version";
                    effectiveErrors = boundErrorMessage(
                            effectiveErrors == null || effectiveErrors.isBlank()
                                    ? List.of(linkageErr)
                                    : List.of(effectiveErrors, linkageErr)
                    );
                    log.warn("Job {} failed linkage check: {}", finalJobId, linkageErr);
                }
            }

            if (existingJobId != null) {
                int updated = jdbcTemplate.update(
                        """
                        UPDATE ingestion_jobs
                        SET dataset_version_id = ?,
                            status = ?,
                            matches_ingested = ?,
                            matches_skipped = ?,
                            error_message = ?,
                            last_heartbeat_at = ?,
                            completed_at = ?
                        WHERE id = ? AND status = 'RUNNING'
                        """,
                        resolvedDatasetId,
                        effectiveJobStatus,
                        response.importedCount(),
                        response.skippedDuplicateCount(),
                        effectiveErrors,
                        now,
                        now,
                        finalJobId
                );
                if (updated == 0) {
                    return new FinalizedJobResult(finalJobId, "FAILED");
                }
            } else {
                jdbcTemplate.update(
                        """
                        INSERT INTO ingestion_jobs (id, dataset_version_id, status, source_name, files_processed, matches_ingested, matches_skipped, error_message, started_at, last_heartbeat_at, completed_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        finalJobId,
                        resolvedDatasetId,
                        effectiveJobStatus,
                        sourceLabel,
                        entries.size(),
                        response.importedCount(),
                        response.skippedDuplicateCount(),
                        effectiveErrors,
                        now,
                        now,
                        now
                );
            }
            return new FinalizedJobResult(finalJobId, effectiveJobStatus);
        });
        return result != null ? result : new FinalizedJobResult(finalJobId, response.jobStatus());
    }

    private interface HeartbeatLease extends AutoCloseable {
        HeartbeatLease NOOP = () -> {};

        @Override
        void close();
    }

    record FinalizedJobResult(UUID jobId, String jobStatus) {
    }

    private static String sanitizeEntryError(String sourceName, Exception ex) {
        String safeName = (sourceName == null || sourceName.isBlank()) ? "entry" : sourceName;
        if (ex instanceof DataAccessException || ex instanceof PersistenceException
                || hasCause(ex, SQLException.class)) {
            log.warn("Canonical match persistence failed for {}: {}", safeName, ex.getMessage(), ex);
            return safeName + ": Match persistence failed due to database validation constraint";
        }
        if (ex instanceof IllegalArgumentException
                || ex instanceof UnsupportedCricketRuleException
                || ex instanceof InvalidMatchStateException) {
            String msg = ex.getMessage();
            if (msg == null || msg.isBlank()) {
                return safeName + ": Invalid Cricsheet match payload";
            }
            return safeName + ": " + msg;
        }
        log.warn("Unexpected error ingesting {}: {}", safeName, ex.getMessage(), ex);
        return safeName + ": Match ingestion failed due to unexpected processing error";
    }

    private static boolean isCanonicalIdentityUniqueViolation(Throwable t) {
        Throwable cursor = t;
        int depth = 0;
        while (cursor != null && depth++ < 16) {
            if (cursor instanceof SQLException sqlEx && "23505".equals(sqlEx.getSQLState())) {
                String msg = (sqlEx.getMessage() != null ? sqlEx.getMessage() : "").toLowerCase(Locale.ROOT);
                if (msg.contains("uq_matches_source_canonical_key")
                        || msg.contains("uq_matches_source_external_id_lower")
                        || msg.contains("uq_matches_source_cricsheet_id")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static boolean hasCause(Throwable t, Class<? extends Throwable> targetType) {
        Throwable cursor = t;
        int depth = 0;
        while (cursor != null && depth++ < 16) {
            if (targetType.isInstance(cursor)) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private String serializeCoverageJson(Map<String, Object> coverage) {
        try {
            return objectMapper.writeValueAsString(coverage);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private static String boundErrorMessage(List<String> errors) {
        if (errors == null || errors.isEmpty()) {
            return null;
        }
        String joined = String.join("; ", errors);
        if (joined.length() <= MAX_ERROR_MESSAGE_LENGTH) {
            return joined;
        }
        return joined.substring(0, MAX_ERROR_MESSAGE_LENGTH - 15) + "... [truncated]";
    }

    private static String computeJobStatus(int imported, int failed) {
        return computeJobStatus(imported, failed, 0);
    }

    private static String computeJobStatus(int imported, int failed, int hashConflicts) {
        if ((failed > 0 || hashConflicts > 0) && imported > 0) {
            return "COMPLETED_WITH_ERRORS";
        }
        if ((failed > 0 || hashConflicts > 0) && imported == 0) {
            return "FAILED";
        }
        return "COMPLETED";
    }

    private SingleImportOutcome importSingleCanonicalMatch(String sourceName, String jsonContent) {
        UUID tempId = UUID.randomUUID();
        JsonNode root = cricsheetParser.readJsonTree(jsonContent);
        String canonicalSha = CricsheetParser.computeCanonicalJsonSha256(root);
        ParsedCricsheetMatch parsed = cricsheetParser.parse(root, canonicalSha, tempId);

        CanonicalMatchIdentity identity = CricsheetParser.normalizeMatchIdentity(sourceName, parsed.payloadSha256());
        String externalMatchId = identity.externalMatchId();
        String cricsheetMatchId = identity.cricsheetMatchId();
        String numericPrefixCandidate = identity.numericPrefixCandidate();
        String legacyRawExtId = legacyBoundExternalMatchId(sourceName, parsed.payloadSha256());
        String numericIdentityKey = cricsheetMatchId != null ? cricsheetMatchId : numericPrefixCandidate;
        String naturalKey = buildNaturalMatchKey(parsed);
        String secondaryNaturalKey = naturalKey == null ? buildSecondaryNaturalMatchKeyWithoutNumber(parsed) : null;

        // Acquire advisory locks in deterministic lexicographical order to prevent deadlock inversion.
        String normalizedExtId = externalMatchId.trim().toLowerCase(Locale.ROOT);
        String normalizedLegacyExtId = legacyRawExtId.trim().toLowerCase(Locale.ROOT);
        if (jdbcTemplate != null) {
            TreeSet<String> lockKeys = new TreeSet<>();
            lockKeys.add("CRICSHEET_ARCHIVE:" + normalizedExtId);
            if (cricsheetMatchId != null) {
                lockKeys.add("CRICSHEET_ID:" + cricsheetMatchId);
            }
            if (numericPrefixCandidate != null && !numericPrefixCandidate.equals(cricsheetMatchId)) {
                lockKeys.add("CRICSHEET_ID:" + numericPrefixCandidate);
            }
            if (!normalizedLegacyExtId.equals(normalizedExtId)) {
                lockKeys.add("CRICSHEET_ARCHIVE:" + normalizedLegacyExtId);
            }
            if (naturalKey != null) {
                lockKeys.add("CRICSHEET_MATCH_KEY:" + naturalKey);
            }
            if (secondaryNaturalKey != null) {
                lockKeys.add("CRICSHEET_MATCH_KEY:" + secondaryNaturalKey);
            }
            lockKeys.add("SHA256:" + parsed.payloadSha256());
            for (String lockKey : lockKeys) {
                jdbcTemplate.query(
                        "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                        rs -> {},
                        lockKey
                );
            }
        }

        String bucket = reconciliationAdapter.classifyCuratedBucket(parsed);
        Optional<MatchEntity> existingByIdentity = Optional.empty();
        if (cricsheetMatchId != null) {
            existingByIdentity = matchRepository
                    .findFirstBySourceAndCricsheetMatchIdAndCanonicalArchiveTrue("CRICSHEET_ARCHIVE", cricsheetMatchId);
        }
        if (existingByIdentity.isEmpty() && numericPrefixCandidate != null) {
            existingByIdentity = matchRepository
                    .findFirstBySourceAndCricsheetMatchIdAndCanonicalArchiveTrue("CRICSHEET_ARCHIVE", numericPrefixCandidate);
        }
        if (existingByIdentity.isEmpty() && numericIdentityKey != null && numericIdentityKey.matches("^[0-9]+$")) {
            List<MatchEntity> prefixCandidates = matchRepository
                    .findCanonicalByExternalIdPrefix("CRICSHEET_ARCHIVE", numericIdentityKey);
            for (MatchEntity candidate : prefixCandidates) {
                if (matchesNumericCanonicalIdentity(candidate, numericIdentityKey)) {
                    existingByIdentity = Optional.of(candidate);
                    break;
                }
            }
        }
        if (existingByIdentity.isEmpty() && numericIdentityKey != null) {
            existingByIdentity = matchRepository
                    .findFirstBySourceAndCanonicalMatchKeyAndCanonicalArchiveTrue("CRICSHEET_ARCHIVE", numericIdentityKey.toLowerCase(Locale.ROOT));
        }
        if (existingByIdentity.isEmpty()) {
            existingByIdentity = matchRepository
                    .findFirstBySourceAndExternalMatchIdAndCanonicalArchiveTrue("CRICSHEET_ARCHIVE", normalizedExtId);
        }
        if (existingByIdentity.isEmpty() && !normalizedLegacyExtId.equals(normalizedExtId)) {
            existingByIdentity = matchRepository
                    .findFirstBySourceAndExternalMatchIdAndCanonicalArchiveTrue("CRICSHEET_ARCHIVE", normalizedLegacyExtId);
        }
        if (existingByIdentity.isEmpty() && naturalKey != null) {
            String t1 = parsed.teamA().trim().toLowerCase(Locale.ROOT);
            String t2 = parsed.teamB().trim().toLowerCase(Locale.ROOT);
            String mn = parsed.matchNumber().trim().toLowerCase(Locale.ROOT);
            List<MatchEntity> byNatural = matchRepository.findCanonicalByNaturalMatchKey(
                    "CRICSHEET_ARCHIVE", parsed.matchDate(), parsed.format(), t1, t2, mn
            );
            if (!byNatural.isEmpty()) {
                existingByIdentity = Optional.of(byNatural.get(0));
            }
        }
        if (existingByIdentity.isEmpty() && secondaryNaturalKey != null) {
            String t1 = parsed.teamA().trim().toLowerCase(Locale.ROOT);
            String t2 = parsed.teamB().trim().toLowerCase(Locale.ROOT);
            String comp = parsed.competition() != null ? parsed.competition().trim().toLowerCase(Locale.ROOT) : "";
            String season = parsed.season() != null ? parsed.season().trim().toLowerCase(Locale.ROOT) : "";
            String batFirst = parsed.battingFirstTeam().trim().toLowerCase(Locale.ROOT);
            List<MatchEntity> bySecondary = matchRepository.findCanonicalByNaturalMatchKeyWithoutNumber(
                    "CRICSHEET_ARCHIVE", parsed.matchDate(), parsed.format(), t1, t2, comp, season, batFirst
            );
            for (MatchEntity candidate : bySecondary) {
                String existingNumId = extractNumericCanonicalKey(candidate);
                // Avoid colliding two genuinely distinct official Cricsheet numeric IDs (e.g., doubleheaders)
                if (numericIdentityKey != null && existingNumId != null && !numericIdentityKey.equals(existingNumId)) {
                    continue;
                }
                existingByIdentity = Optional.of(candidate);
                break;
            }
        }
        if (existingByIdentity.isPresent()) {
            boolean hashConflict = !parsed.payloadSha256().equals(existingByIdentity.get().getPayloadSha256());
            String existingNumId = extractNumericCanonicalKey(existingByIdentity.get());
            String conflictTarget = existingByIdentity.get().getCricsheetMatchId() != null
                    ? existingByIdentity.get().getCricsheetMatchId()
                    : (existingNumId != null ? existingNumId : externalMatchId);
            String reason = hashConflict
                    ? sourceName + ": Duplicate canonical identity (CRICSHEET_ARCHIVE, " + conflictTarget + ") with changed payload hash"
                    : null;
            return new SingleImportOutcome(true, RecordStatus.DUPLICATE, bucket, hashConflict, false,
                    reason != null ? List.of(reason) : List.of(), reason, null,
                    parsed.competition(), parsed.matchDate() != null ? parsed.matchDate().getYear() : null, parsed.payloadSha256());
        }

        Optional<MatchEntity> existingByHash = matchRepository.findFirstByPayloadSha256AndCanonicalArchiveTrue(parsed.payloadSha256());
        if (existingByHash.isPresent()) {
            return new SingleImportOutcome(true, RecordStatus.DUPLICATE, bucket, false, false, List.of(), null, null,
                    parsed.competition(), parsed.matchDate() != null ? parsed.matchDate().getYear() : null, parsed.payloadSha256());
        }

        // Evaluate pre-flight guards BEFORE MatchEngine replay so unsupported D/L/revised-overs/etc.
        // are deterministically quarantined as UNSUPPORTED_EVENT instead of failing mid-replay.
        List<String> preFlightReasons = reconciliationAdapter.evaluatePreFlightGuards(parsed, bucket);
        if (!preFlightReasons.isEmpty()) {
            String reason = sourceName + ": " + RecordStatus.UNSUPPORTED_EVENT + " - " + String.join("; ", preFlightReasons);
            return new SingleImportOutcome(
                    false,
                    RecordStatus.UNSUPPORTED_EVENT,
                    bucket,
                    false,
                    false,
                    preFlightReasons,
                    reason,
                    null,
                    parsed.competition(),
                    parsed.matchDate() != null ? parsed.matchDate().getYear() : null,
                    parsed.payloadSha256()
            );
        }
        List<String> nonScoringWarnings = reconciliationAdapter.extractNonScoringMissingWarnings(parsed);
        if (!nonScoringWarnings.isEmpty()) {
            log.info("{}: {}", sourceName, String.join("; ", nonScoringWarnings));
        }

        // Validate full replayability through MatchEngine and reconcile before persisting
        MatchState replayed = replayService.dryRunParsedMatch(tempId, parsed);
        ReconciliationResult reconciliation = reconciliationAdapter.reconcileWithReplayedState(parsed, replayed);
        if (!reconciliation.preserveRecord()) {
            String reason = sourceName + ": " + reconciliation.status() + " - " + String.join("; ", reconciliation.reasons());
            return new SingleImportOutcome(
                    false,
                    reconciliation.status(),
                    reconciliation.curatedBucket(),
                    false,
                    false,
                    reconciliation.reasons(),
                    reason,
                    null,
                    parsed.competition(),
                    parsed.matchDate() != null ? parsed.matchDate().getYear() : null,
                    parsed.payloadSha256()
            );
        }

        MatchEntity match = matchService.createMatchEntity(
                parsed.teamA(),
                parsed.teamB(),
                parsed.battingFirstTeam(),
                parsed.venue(),
                parsed.matchDate(),
                parsed.oversPerInnings(),
                parsed.format(),
                parsed.competition(),
                parsed.season(),
                parsed.matchNumber(),
                parsed.outcomeType(),
                parsed.winnerTeam(),
                truncateFielderOrSummary("resultSummary", parsed.resultSummary(), 255),
                "CRICSHEET_ARCHIVE",
                externalMatchId,
                cricsheetMatchId,
                parsed.payloadSha256(),
                true,
                parsed.daysScheduled()
        );

        matchRepository.flush();
        Map<String, UUID> playerIds = replayService.registerPlayersForParsedMatch(parsed);
        linkCanonicalMetadata(match.getId(), parsed);
        persistRevisedInningsLegalBalls(match.getId(), parsed);
        List<BallEvent> boundEvents = rebindEventsForMatch(match.getId(), parsed.events());
        List<ParsedSuperOverEvent> boundSuperOverDeliveries = rebindSuperOverDeliveriesForMatch(match.getId(), parsed.superOverDeliveries());

        MatchState working = parsed.format() == MatchFormat.TEST
                ? MatchState.initialTest(match.getId(), parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(), parsed.daysScheduled())
                : MatchState.initialLimitedOvers(match.getId(), parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(),
                parsed.oversPerInnings() != null ? parsed.oversPerInnings() : 20, parsed.format());

        Instant now = Instant.now();
        List<BallEventEntity> entities = new ArrayList<>(boundEvents.size());
        for (BallEvent ev : boundEvents) {
            if (working.format() != MatchFormat.TEST
                    && ev.inningsNumber() == 2
                    && working.currentInningsNumber() == 1) {
                ParsedInningsMeta inn2Meta = parsed.inningsMetadata().stream()
                        .filter(m -> m.inningsNumber() == 2).findFirst().orElse(null);
                Integer adjTarget = inn2Meta != null ? inn2Meta.targetRuns() : null;
                working = matchEngine.concludeLimitedOversInnings(working, adjTarget);
                if (adjTarget != null) {
                    inningsRepository.findByMatchIdAndInningsNumber(match.getId(), 2).ifPresent(ie -> {
                        ie.setTargetRuns(adjTarget);
                        inningsRepository.save(ie);
                    });
                }
            }
            if (working.format() == MatchFormat.TEST && ev.inningsNumber() > working.currentInningsNumber()) {
                int curr = working.currentInningsNumber();
                ParsedInningsMeta prevMeta = parsed.inningsMetadata().stream()
                        .filter(m -> m.inningsNumber() == curr).findFirst().orElse(null);
                if (prevMeta != null && prevMeta.declared() && working.currentInnings().status() != InningsStatus.COMPLETED) {
                    working = matchEngine.declareInnings(working, false);
                    final int declInn = curr;
                    inningsRepository.findByMatchIdAndInningsNumber(match.getId(), declInn).ifPresent(ie -> {
                        ie.setDeclared(true);
                        inningsRepository.save(ie);
                    });
                }
            }
            if (working.format() == MatchFormat.TEST && ev.inningsNumber() == 3 && !working.followOnEnforced()) {
                ParsedInningsMeta inn3 = parsed.inningsMetadata().stream()
                        .filter(m -> m.inningsNumber() == 3).findFirst().orElse(null);
                if (inn3 != null && inn3.followOn()) {
                    working = matchEngine.enforceFollowOn(working);
                    inningsRepository.findByMatchIdAndInningsNumber(match.getId(), 3).ifPresent(ie -> {
                        ie.setBattingTeam(inn3.battingTeam());
                        ie.setBowlingTeam(inn3.bowlingTeam());
                        ie.setFollowOn(true);
                        inningsRepository.save(ie);
                    });
                    inningsRepository.findByMatchIdAndInningsNumber(match.getId(), 4).ifPresent(ie -> {
                        ie.setBattingTeam(inn3.bowlingTeam());
                        ie.setBowlingTeam(inn3.battingTeam());
                        inningsRepository.save(ie);
                    });
                }
            }

            BallEvent boundEvent = ev.withPlayerIds(
                    playerIds.get(ev.batter()),
                    playerIds.get(ev.nonStriker()),
                    playerIds.get(ev.bowler()),
                    ev.dismissedBatter() != null ? playerIds.get(ev.dismissedBatter()) : null
            );
            working = matchEngine.apply(working, boundEvent);
            var innState = working.innings(boundEvent.inningsNumber());
            BallEvent normalized = innState.deliveries().get(innState.deliveries().size() - 1);
            BallEventEntity entity = BallEventEntity.fromDomain(normalized, now);
            if (parsed.isNonBoundary(ev.inningsNumber(), false, 0, ev.eventSequence())) {
                entity.setNonBoundary(true);
            }
            entities.add(entity);
        }

        if (!entities.isEmpty()) {
            ballEventRepository.saveAll(entities);
            ballEventRepository.flush();
        }

        persistSuperOverInningsAndEvents(match.getId(), parsed.superOverInningsMetadata(), boundSuperOverDeliveries, parsed, playerIds, now);
        persistMatchReplacements(match.getId(), parsed.replacements(), playerIds, now);

        boolean preserveTieBreaker = parsed.outcomeType() == MatchOutcomeType.TIE
                && parsed.metadata() != null
                && parsed.metadata().tieBreakerWinner() != null;
        boolean preserveAdjustedSummary = parsed.outcomeType() == MatchOutcomeType.WIN
                && parsed.metadata() != null
                && parsed.metadata().outcomeMethod() != null;

        if (working.status() == MatchStatus.COMPLETED && !preserveTieBreaker && !preserveAdjustedSummary) {
            match.setOutcomeType(working.outcomeType());
            match.setWinnerTeam(working.winnerTeam());
            match.setResultSummary(truncateFielderOrSummary("resultSummary", working.resultSummary(), 255));
        } else if (parsed.outcomeType() != MatchOutcomeType.IN_PROGRESS) {
            match.setOutcomeType(parsed.outcomeType());
            match.setWinnerTeam(parsed.winnerTeam());
            match.setResultSummary(truncateFielderOrSummary("resultSummary", parsed.resultSummary(), 255));
        }
        if (match.getOutcomeType() == MatchOutcomeType.TIE && parsed.metadata() != null) {
            String tbMethod = parsed.metadata().tieBreakerMethod();
            String tbWinner = parsed.metadata().tieBreakerWinner();
            match.setTieBreakerMethod(tbMethod != null && !tbMethod.isBlank() ? tbMethod.trim() : null);
            match.setTieBreakerWinner(tbWinner != null && !tbWinner.isBlank() ? tbWinner.trim() : null);
        } else {
            match.setTieBreakerMethod(null);
            match.setTieBreakerWinner(null);
        }
        String rawOutcomeMethod = parsed.metadata() != null ? parsed.metadata().outcomeMethod() : null;
        if (rawOutcomeMethod != null && !rawOutcomeMethod.isBlank()) {
            String trimmedMethod = rawOutcomeMethod.trim();
            if (!CricsheetParser.isApprovedOutcomeMethod(trimmedMethod)) {
                throw new IllegalArgumentException("Unsupported outcome.method for persistence: " + trimmedMethod);
            }
            match.setOutcomeMethod(trimmedMethod);
        } else {
            match.setOutcomeMethod(null);
        }
        match.setUpdatedAt(now);
        matchRepository.save(match);

        analyticsSyncService.syncForMatch(match.getId());

        Integer seasonYear = parsed.matchDate() != null ? parsed.matchDate().getYear() : null;
        boolean mlEligible = CricsheetReconciliationAdapter.isMlEligibleWin(
                parsed, reconciliation.curatedBucket(), reconciliation.status()
        );
        String excludedNote = reconciliation.status() == RecordStatus.EXCLUDED && !reconciliation.reasons().isEmpty()
                ? sourceName + ": EXCLUDED (preserved, not ML-eligible) - " + String.join("; ", reconciliation.reasons())
                : null;
        String dataVersion = parsed.metadata() != null ? parsed.metadata().dataVersion() : null;
        String canonicalKey = cricsheetMatchId != null
                ? cricsheetMatchId.toLowerCase(Locale.ROOT)
                : (numericPrefixCandidate != null ? numericPrefixCandidate.toLowerCase(Locale.ROOT) : normalizedExtId);
        return new SingleImportOutcome(
                false,
                reconciliation.status(),
                reconciliation.curatedBucket(),
                false,
                mlEligible,
                reconciliation.reasons(),
                excludedNote,
                new ImportedMatchSummary(
                        match.getId(),
                        match.getTeamA() + " vs " + match.getTeamB(),
                        match.getFormat(),
                        entities.size() + boundSuperOverDeliveries.size(),
                        match.getResultSummary(),
                        parsed.superOverInningsMetadata().size()
                ),
                parsed.competition(),
                seasonYear,
                parsed.payloadSha256(),
                dataVersion,
                canonicalKey,
                nonScoringWarnings
        );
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

    private static String extractNumericCanonicalKey(MatchEntity candidate) {
        if (candidate == null) {
            return null;
        }
        if (candidate.getCricsheetMatchId() != null && candidate.getCricsheetMatchId().matches("^[0-9]+$")) {
            return candidate.getCricsheetMatchId();
        }
        String ext = candidate.getExternalMatchId();
        if (ext == null || ext.isBlank()) {
            return null;
        }
        try {
            CanonicalMatchIdentity id = CricsheetParser.normalizeMatchIdentity(ext, candidate.getPayloadSha256());
            return id.cricsheetMatchId() != null ? id.cricsheetMatchId() : id.numericPrefixCandidate();
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean matchesNumericCanonicalIdentity(MatchEntity candidate, String numericKey) {
        String candidateKey = extractNumericCanonicalKey(candidate);
        return numericKey != null && numericKey.equals(candidateKey);
    }

    private UUID findContainingDatasetVersionForHashes(List<String> skippedDuplicateHashes) {
        if (skippedDuplicateHashes == null || skippedDuplicateHashes.isEmpty()) {
            return null;
        }
        java.util.Set<String> uniqueHashes = new java.util.LinkedHashSet<>(skippedDuplicateHashes);
        List<MatchEntity> matches = matchRepository.findBySourceAndPayloadSha256InAndCanonicalArchiveTrue(
                "CRICSHEET_ARCHIVE", uniqueHashes
        );
        if (matches.isEmpty()) {
            return null;
        }
        String[] targetIdsArray = matches.stream()
                .map(m -> m.getId().toString())
                .distinct()
                .toArray(String[]::new);
        if (targetIdsArray.length == 0) {
            return null;
        }
        String sql = """
                SELECT id
                FROM dataset_versions
                WHERE source_name = 'CRICSHEET'
                  AND matches_count > 0
                  AND coverage_json IS NOT NULL
                  AND coverage_json ~ '^\\s*\\{'
                  AND jsonb_exists_all(
                      (CASE WHEN jsonb_typeof(coverage_json::jsonb -> 'reconciledMatchIds') = 'array'
                            THEN coverage_json::jsonb -> 'reconciledMatchIds'
                            ELSE '[]'::jsonb END)
                      ||
                      (CASE WHEN jsonb_typeof(coverage_json::jsonb -> 'preservedExcludedMatchIds') = 'array'
                            THEN coverage_json::jsonb -> 'preservedExcludedMatchIds'
                            ELSE '[]'::jsonb END),
                      ?::text[]
                  )
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """;
        List<UUID> found = jdbcTemplate.query(con -> {
            var ps = con.prepareStatement(sql);
            ps.setArray(1, con.createArrayOf("text", targetIdsArray));
            return ps;
        }, (rs, rowNum) -> rs.getObject("id", UUID.class));
        return found.isEmpty() ? null : found.get(0);
    }

    private void extractZipEntries(
            MultipartFile zipFile,
            List<ImportEntry> out,
            long[] cumulativeDecompressedBytes,
            int[] cumulativeInspectedEntries
    ) throws IOException {
        long totalZipCompressedBytes = Math.max(0L, zipFile.getSize());
        long zipDecompressedBytes = 0L;

        try (BufferedInputStream bis = new BufferedInputStream(zipFile.getInputStream())) {
            bis.mark(4);
            byte[] sig = bis.readNBytes(4);
            if (sig.length < 4 || sig[0] != 0x50 || sig[1] != 0x4B
                    || ((sig[2] != 0x03 || sig[3] != 0x04)
                        && (sig[2] != 0x05 || sig[3] != 0x06)
                        && (sig[2] != 0x07 || sig[3] != 0x08))) {
                throw new IllegalArgumentException("Uploaded .zip file has an invalid ZIP signature");
            }
            bis.reset();

            try (ZipInputStream zis = new ZipInputStream(bis, StandardCharsets.UTF_8)) {
                ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                cumulativeInspectedEntries[0]++;
                if (cumulativeInspectedEntries[0] > MAX_ZIP_ENTRIES_INSPECTED) {
                    throw new IllegalArgumentException("Upload batch exceeds maximum of " + MAX_ZIP_ENTRIES_INSPECTED + " inspected entries");
                }
                String safeName = validateArchivePath(entry.getName(), true);
                if (entry.isDirectory() || safeName.startsWith("__MACOSX/") || safeName.equals("__MACOSX")
                        || safeName.endsWith("/.DS_Store") || safeName.equals(".DS_Store")) {
                    continue;
                }

                String lower = safeName.toLowerCase(Locale.ROOT);
                boolean isReadme = lower.equals("readme.txt") || lower.endsWith("/readme.txt");
                if (!lower.endsWith(".json") && !isReadme) {
                    throw new IllegalArgumentException("Unsupported file type inside zip archive (only .json allowed): " + safeName);
                }

                long entryMax = isReadme ? MAX_README_BYTES : MAX_JSON_BYTES;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                long entryBytes = 0L;
                int read;
                while ((read = zis.read(buffer)) != -1) {
                    entryBytes += read;
                    if (entryBytes > entryMax) {
                        throw new IllegalArgumentException("Zip entry exceeds " + (isReadme ? "64KB README" : "5MB") + " limit: " + safeName);
                    }
                    cumulativeDecompressedBytes[0] += read;
                    if (cumulativeDecompressedBytes[0] > MAX_CUMULATIVE_DECOMPRESSED_BYTES) {
                        throw new IllegalArgumentException("Cumulative uncompressed archive payload exceeds 50MB limit");
                    }
                    if (!isReadme) {
                        baos.write(buffer, 0, read);
                    }
                }
                zipDecompressedBytes += entryBytes;

                long entryCompressedSize = entry.getCompressedSize();
                if (entryBytes > MIN_BYTES_FOR_RATIO_CHECK && entryCompressedSize > 0
                        && ((double) entryBytes / (double) entryCompressedSize) > MAX_COMPRESSION_RATIO) {
                    throw new IllegalArgumentException("Archive entry exceeds safe compression ratio (potential zip bomb): " + safeName);
                }
                if (zipDecompressedBytes > MIN_BYTES_FOR_RATIO_CHECK && totalZipCompressedBytes > 0
                        && ((double) zipDecompressedBytes / (double) totalZipCompressedBytes) > MAX_COMPRESSION_RATIO) {
                    throw new IllegalArgumentException("Archive exceeds safe compression ratio (potential zip bomb)");
                }

                if (!isReadme) {
                    out.add(new ImportEntry(safeName, decodeStrictUtf8(baos.toByteArray(), safeName)));
                    if (out.size() > MAX_ENTRIES_PER_BATCH) {
                        throw new IllegalArgumentException("Zip archive exceeds maximum batch size of " + MAX_ENTRIES_PER_BATCH + " matches");
                    }
                }
            }
            }
        } catch (ZipException | EOFException ex) {
            throw new IllegalArgumentException("Malformed, truncated, or unsupported encrypted ZIP archive", ex);
        }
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

    private static String legacyBoundExternalMatchId(String sourceName, String payloadSha256) {
        if (sourceName == null || sourceName.isBlank()) {
            return payloadSha256 != null && payloadSha256.length() >= 12
                    ? "cricsheet-" + payloadSha256.substring(0, 12)
                    : "cricsheet";
        }
        String normalized = sourceName.trim();
        if (normalized.length() <= MAX_EXTERNAL_MATCH_ID_LENGTH) {
            return normalized;
        }
        int slash = normalized.lastIndexOf('/');
        String baseName = slash >= 0 && slash + 1 < normalized.length()
                ? normalized.substring(slash + 1)
                : normalized;
        if (baseName.length() <= MAX_EXTERNAL_MATCH_ID_LENGTH) {
            return baseName;
        }
        String suffix = payloadSha256 != null && payloadSha256.length() >= 8
                ? "-" + payloadSha256.substring(0, 8)
                : "";
        int prefixLen = Math.max(0, MAX_EXTERNAL_MATCH_ID_LENGTH - suffix.length());
        return baseName.substring(0, prefixLen) + suffix;
    }

    private List<BallEvent> rebindEventsForMatch(UUID matchId, List<BallEvent> events) {
        List<BallEvent> rebound = new ArrayList<>(events.size());
        for (BallEvent ev : events) {
            String key = "replay-" + matchId + "-inn-" + ev.inningsNumber() + "-seq-" + ev.eventSequence();
            rebound.add(new BallEvent(
                    ev.eventId(), key, matchId, ev.inningsNumber(), ev.eventSequence(),
                    ev.overNumber(), ev.ballNumber(), ev.batter(), ev.nonStriker(), ev.bowler(),
                    ev.batterRuns(), ev.extras(), ev.extraType(), ev.totalRuns(), ev.legalDelivery(),
                    ev.wicket(), ev.dismissalType(), ev.dismissedBatter(), ev.nextBatter(),
                    ev.eventTimestamp(), ev.effectiveWidesRuns(), ev.effectiveNoballsRuns(),
                    ev.effectiveByesRuns(), ev.effectiveLegbyesRuns(), ev.effectivePenaltyRuns(),
                    truncateFielderOrSummary("fielderNames", ev.fielderNames(), 255),
                    ev.batterPlayerId(), ev.nonStrikerPlayerId(), ev.bowlerPlayerId(), ev.dismissedPlayerId()
            ));
        }
        return rebound;
    }

    private List<ParsedSuperOverEvent> rebindSuperOverDeliveriesForMatch(UUID matchId, List<ParsedSuperOverEvent> deliveries) {
        List<ParsedSuperOverEvent> rebound = new ArrayList<>(deliveries.size());
        for (ParsedSuperOverEvent so : deliveries) {
            BallEvent ev = so.event();
            String key = "so-" + matchId + "-r" + so.superOverRound() + "-inn" + ev.inningsNumber() + "-seq-" + ev.eventSequence();
            BallEvent boundEv = new BallEvent(
                    ev.eventId(), key, matchId, ev.inningsNumber(), ev.eventSequence(),
                    ev.overNumber(), ev.ballNumber(), ev.batter(), ev.nonStriker(), ev.bowler(),
                    ev.batterRuns(), ev.extras(), ev.extraType(), ev.totalRuns(), ev.legalDelivery(),
                    ev.wicket(), ev.dismissalType(), ev.dismissedBatter(), ev.nextBatter(),
                    ev.eventTimestamp(), ev.effectiveWidesRuns(), ev.effectiveNoballsRuns(),
                    ev.effectiveByesRuns(), ev.effectiveLegbyesRuns(), ev.effectivePenaltyRuns(),
                    truncateFielderOrSummary("fielderNames", ev.fielderNames(), 255),
                    ev.batterPlayerId(), ev.nonStrikerPlayerId(), ev.bowlerPlayerId(), ev.dismissedPlayerId()
            );
            rebound.add(new ParsedSuperOverEvent(so.superOverRound(), boundEv));
        }
        return rebound;
    }

    private String peekFormatBucket(String jsonContent) {
        try {
            JsonNode root = cricsheetParser.readJsonTree(jsonContent);
            JsonNode info = root.path("info");
            if (!info.isObject()) {
                return CricsheetReconciliationAdapter.UNKNOWN_FORMAT;
            }
            String rawMatchType = info.path("match_type").asText("").trim().toUpperCase(Locale.ROOT);
            MatchFormat fmt = switch (rawMatchType) {
                case "T20", "IT20" -> MatchFormat.T20;
                case "ODI", "ODM" -> MatchFormat.ODI;
                case "TEST", "MDM" -> MatchFormat.TEST;
                default -> null;
            };
            String comp = info.path("event").path("name").isTextual() ? info.path("event").path("name").asText() : null;
            String teamType = info.hasNonNull("team_type") ? info.get("team_type").asText() : null;
            String gender = info.hasNonNull("gender") ? info.get("gender").asText() : null;
            return reconciliationAdapter.classifyCuratedBucket(fmt, comp, rawMatchType, teamType, gender);
        } catch (Exception ignored) {
            return CricsheetReconciliationAdapter.UNKNOWN_FORMAT;
        }
    }

    private static String truncateFielderOrSummary(String fieldName, String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        log.warn("Truncating oversized {} field from {} to {} characters", fieldName, value.length(), maxLen);
        return value.substring(0, maxLen - 3) + "...";
    }

    private static String truncateNullable(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private static String validateArchivePath(String rawName, boolean insideZip) {
        if (rawName == null || rawName.isBlank()) {
            throw new IllegalArgumentException("Archive entry name must not be blank");
        }
        if (rawName.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid null byte in archive filename");
        }
        if (rawName.contains("\\") || DRIVE_PREFIX_PATTERN.matcher(rawName).matches() || rawName.startsWith("/")) {
            throw new IllegalArgumentException("Unsafe archive path rejected: " + rawName);
        }
        String[] segments = rawName.split("/");
        for (String segment : segments) {
            if ("..".equals(segment)) {
                throw new IllegalArgumentException("Path traversal entry rejected: " + rawName);
            }
        }
        if (rawName.contains("..")) {
            throw new IllegalArgumentException("Path traversal sequence rejected: " + rawName);
        }
        if (insideZip && rawName.endsWith("/")) {
            return rawName;
        }
        try {
            java.nio.file.Path parsedPath = java.nio.file.Paths.get(rawName);
            if (parsedPath.isAbsolute() || parsedPath.normalize().startsWith("..")) {
                throw new IllegalArgumentException("Unsafe normalized archive path rejected: " + rawName);
            }
        } catch (java.nio.file.InvalidPathException ex) {
            throw new IllegalArgumentException("Invalid archive path rejected: " + rawName);
        }
        return rawName;
    }

    public record ImportEntry(String sourceName, String jsonContent) {
    }

    private record SingleImportOutcome(
            boolean duplicate,
            RecordStatus recordStatus,
            String formatBucket,
            boolean hashConflict,
            boolean mlEligible,
            List<String> reasons,
            String rejectionReason,
            ImportedMatchSummary summary,
            String competition,
            Integer seasonYear,
            String payloadSha256,
            String dataVersion,
            String canonicalMatchKey,
            List<String> metadataWarnings
    ) {
        SingleImportOutcome(
                boolean duplicate,
                RecordStatus recordStatus,
                String formatBucket,
                boolean hashConflict,
                boolean mlEligible,
                List<String> reasons,
                String rejectionReason,
                ImportedMatchSummary summary,
                String competition,
                Integer seasonYear,
                String payloadSha256
        ) {
            this(duplicate, recordStatus, formatBucket, hashConflict, mlEligible, reasons,
                    rejectionReason, summary, competition, seasonYear, payloadSha256, null, null, List.of());
        }
    }

    public record ImportedMatchSummary(
            UUID matchId,
            String teams,
            MatchFormat format,
            int deliveriesCount,
            String resultSummary,
            int superOverInningsCount
    ) {
        public ImportedMatchSummary(UUID matchId, String teams, MatchFormat format, int deliveriesCount, String resultSummary) {
            this(matchId, teams, format, deliveriesCount, resultSummary, 0);
        }
    }

    void persistRevisedInningsLegalBalls(UUID matchId, ParsedCricsheetMatch parsed) {
        if (parsed.inningsMetadata() == null || parsed.inningsMetadata().isEmpty()) {
            return;
        }
        int bpo = (parsed.metadata() != null && parsed.metadata().ballsPerOver() != null && parsed.metadata().ballsPerOver() > 0)
                ? parsed.metadata().ballsPerOver()
                : CricsheetParser.DEFAULT_BALLS_PER_OVER;
        Integer scheduledMaxBalls = parsed.oversPerInnings() != null ? parsed.oversPerInnings() * bpo : null;
        for (ParsedInningsMeta meta : parsed.inningsMetadata()) {
            if (meta.isSuperOver() || meta.revisedMaxLegalBalls() == null) {
                continue;
            }
            // Only persist revised_max_legal_balls when genuinely different from the scheduled format limit
            // (Cricsheet emits target.overs == info.overs on ~92% of normal unrevised chases).
            if (scheduledMaxBalls != null && meta.revisedMaxLegalBalls().equals(scheduledMaxBalls)) {
                continue;
            }
            inningsRepository.findByMatchIdAndInningsNumber(matchId, meta.inningsNumber()).ifPresent(ie -> {
                ie.setRevisedMaxLegalBalls(meta.revisedMaxLegalBalls());
                inningsRepository.save(ie);
            });
        }
    }

    private void persistMatchReplacements(
            UUID matchId,
            List<CricsheetParser.ParsedReplacement> replacements,
            Map<String, UUID> playerIds,
            Instant now
    ) {
        if (jdbcTemplate == null || replacements == null || replacements.isEmpty()) {
            return;
        }
        java.time.OffsetDateTime ts = java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC);
        for (CricsheetParser.ParsedReplacement rep : replacements) {
            UUID playerInId = rep.playerInName() != null ? playerIds.get(rep.playerInName()) : null;
            UUID playerOutId = rep.playerOutName() != null ? playerIds.get(rep.playerOutName()) : null;
            jdbcTemplate.update(
                    """
                    INSERT INTO match_replacements (
                        id, match_id, innings_number, is_super_over, super_over_round,
                        event_sequence, replacement_index, scope, reason, role_name, team_name,
                        player_in_name, player_out_name, player_in_id, player_out_id, created_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    matchId,
                    rep.inningsNumber(),
                    rep.isSuperOver(),
                    rep.superOverRound(),
                    rep.eventSequence(),
                    rep.replacementIndex(),
                    rep.scope(),
                    rep.reason(),
                    rep.roleName(),
                    rep.teamName(),
                    rep.playerInName(),
                    rep.playerOutName(),
                    playerInId,
                    playerOutId,
                    ts
            );
        }
    }

    private void persistSuperOverInningsAndEvents(
            UUID matchId,
            List<ParsedInningsMeta> superOverInningsMetadata,
            List<ParsedSuperOverEvent> superOverDeliveries,
            ParsedCricsheetMatch parsed,
            Map<String, UUID> playerIds,
            Instant now
    ) {
        if (jdbcTemplate == null || superOverInningsMetadata.isEmpty()) {
            return;
        }
        java.time.OffsetDateTime ts = java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC);
        for (ParsedInningsMeta meta : superOverInningsMetadata) {
            jdbcTemplate.update(
                    """
                    INSERT INTO innings (
                        id, match_id, innings_number, batting_team, bowling_team,
                        declared, forfeited, follow_on, target_runs, is_super_over, super_over_round, created_at
                    ) VALUES (?, ?, ?, ?, ?, false, false, false, ?, true, ?, ?)
                    """,
                    UUID.randomUUID(),
                    matchId,
                    meta.inningsNumber(),
                    meta.battingTeam(),
                    meta.bowlingTeam(),
                    meta.targetRuns(),
                    meta.superOverRound(),
                    ts
            );
        }

        for (ParsedSuperOverEvent so : superOverDeliveries) {
            BallEvent ev = so.event();
            jdbcTemplate.update(
                    """
                    INSERT INTO ball_events (
                        id, idempotency_key, match_id, innings_number, event_sequence,
                        over_number, ball_number, batter, non_striker, bowler,
                        batter_player_id, non_striker_player_id, bowler_player_id, dismissed_player_id,
                        batter_runs, extras, extra_type,
                        wides_runs, noballs_runs, byes_runs, legbyes_runs, penalty_runs,
                        total_runs, legal_delivery, wicket, dismissal_type, dismissed_batter,
                        next_batter, fielder_names, event_timestamp, created_at,
                        is_super_over, super_over_round, non_boundary
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, ?, ?)
                    """,
                    ev.eventId(),
                    ev.idempotencyKey(),
                    matchId,
                    ev.inningsNumber(),
                    ev.eventSequence(),
                    ev.overNumber(),
                    ev.ballNumber(),
                    ev.batter(),
                    ev.nonStriker(),
                    ev.bowler(),
                    playerIds.get(ev.batter()),
                    playerIds.get(ev.nonStriker()),
                    playerIds.get(ev.bowler()),
                    ev.dismissedBatter() != null ? playerIds.get(ev.dismissedBatter()) : null,
                    ev.batterRuns(),
                    ev.extras(),
                    ev.extraType().name(),
                    ev.widesRuns(),
                    ev.noballsRuns(),
                    ev.byesRuns(),
                    ev.legbyesRuns(),
                    ev.penaltyRuns(),
                    ev.totalRuns(),
                    ev.legalDelivery(),
                    ev.wicket(),
                    ev.dismissalType() != null ? ev.dismissalType().name() : null,
                    ev.dismissedBatter(),
                    ev.nextBatter(),
                    ev.fielderNames(),
                    java.time.OffsetDateTime.ofInstant(ev.eventTimestamp(), java.time.ZoneOffset.UTC),
                    ts,
                    so.superOverRound(),
                    parsed.isNonBoundary(ev.inningsNumber(), true, so.superOverRound(), ev.eventSequence())
            );
        }
    }

    private void linkCanonicalMetadata(UUID matchId, ParsedCricsheetMatch parsed) {
        if (jdbcTemplate == null) {
            return;
        }
        java.time.OffsetDateTime now = java.time.OffsetDateTime.now();
        UUID teamAId = upsertTeam(parsed.teamA(), now);
        UUID teamBId = upsertTeam(parsed.teamB(), now);
        UUID venueId = parsed.venue() != null && !parsed.venue().isBlank() ? upsertVenue(parsed.venue(), now) : null;
        UUID compId = parsed.competition() != null && !parsed.competition().isBlank()
                ? upsertCompetition(parsed.competition(), parsed.format() != null ? parsed.format().name() : null, now)
                : null;
        UUID seasonId = parsed.season() != null && !parsed.season().isBlank() ? upsertSeason(parsed.season(), now) : null;

        jdbcTemplate.update(
                """
                UPDATE matches
                SET team_a_id = ?,
                    team_b_id = ?,
                    venue_id = ?,
                    competition_id = ?,
                    season_id = ?,
                    toss_winner_team = ?,
                    toss_decision = ?,
                    player_of_match = ?
                WHERE id = ?
                """,
                teamAId,
                teamBId,
                venueId,
                compId,
                seasonId,
                truncateNullable(parsed.tossWinnerTeam(), 120),
                truncateNullable(parsed.tossDecision(), 16),
                truncateNullable(parsed.playerOfMatch(), 120),
                matchId
        );
    }

    private UUID upsertTeam(String name, java.time.OffsetDateTime now) {
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        jdbcTemplate.update(
                "INSERT INTO teams (id, name, normalized_name, created_at, updated_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT (normalized_name) DO NOTHING",
                UUID.randomUUID(), name.trim(), norm, now, now
        );
        return jdbcTemplate.queryForObject("SELECT id FROM teams WHERE normalized_name = ?", UUID.class, norm);
    }

    private UUID upsertVenue(String name, java.time.OffsetDateTime now) {
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        jdbcTemplate.update(
                "INSERT INTO venues (id, name, normalized_name, created_at, updated_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT (normalized_name) DO NOTHING",
                UUID.randomUUID(), name.trim(), norm, now, now
        );
        return jdbcTemplate.queryForObject("SELECT id FROM venues WHERE normalized_name = ?", UUID.class, norm);
    }

    private UUID upsertCompetition(String name, String format, java.time.OffsetDateTime now) {
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        jdbcTemplate.update(
                "INSERT INTO competitions (id, name, normalized_name, format, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (normalized_name) DO NOTHING",
                UUID.randomUUID(), name.trim(), norm, format, now, now
        );
        return jdbcTemplate.queryForObject("SELECT id FROM competitions WHERE normalized_name = ?", UUID.class, norm);
    }

    private UUID upsertSeason(String label, java.time.OffsetDateTime now) {
        String norm = label.trim().toLowerCase(java.util.Locale.ROOT);
        jdbcTemplate.update(
                "INSERT INTO seasons (id, label, normalized_label, created_at) VALUES (?, ?, ?, ?) ON CONFLICT (normalized_label) DO NOTHING",
                UUID.randomUUID(), label.trim(), norm, now
        );
        return jdbcTemplate.queryForObject("SELECT id FROM seasons WHERE normalized_label = ?", UUID.class, norm);
    }

    public record BatchImportResponse(
            UUID jobId,
            String jobStatus,
            int importedCount,
            int skippedDuplicateCount,
            int failedCount,
            List<ImportedMatchSummary> importedMatches,
            List<String> errors
    ) {
        public BatchImportResponse(
                int importedCount,
                int skippedDuplicateCount,
                int failedCount,
                List<ImportedMatchSummary> importedMatches,
                List<String> errors
        ) {
            this(null, computeJobStatus(importedCount, failedCount), importedCount, skippedDuplicateCount, failedCount, importedMatches, errors);
        }
    }
}
