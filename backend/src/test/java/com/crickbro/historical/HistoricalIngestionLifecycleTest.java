package com.crickbro.historical;

import com.crickbro.domain.MatchEngine;
import com.crickbro.historical.HistoricalIngestionService.BatchImportResponse;
import com.crickbro.historical.HistoricalIngestionService.ImportEntry;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.HistoricalTacticalEventRepository;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.crickbro.persistence.UserProfileEntity;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.security.CurrentUserContext;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.MatchService;
import com.crickbro.service.ReplayService;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class HistoricalIngestionLifecycleTest extends PostgresIntegrationTestSupport {

    @Autowired
    private CricsheetParser cricsheetParser;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private InningsRepository inningsRepository;

    @Autowired
    private BallEventRepository ballEventRepository;

    @Autowired
    private PlayerMatchupStatRepository matchupStatRepository;

    @Autowired
    private HistoricalTacticalEventRepository tacticalEventRepository;

    @Autowired
    private TacticalEventExtractor tacticalEventExtractor;

    @Autowired
    private MatchService matchService;

    @Autowired
    private ReplayService replayService;

    @Autowired
    private MatchEngine matchEngine;

    @Autowired
    private MatchAnalyticsSyncService analyticsSyncService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private HistoricalIngestionAuthorizationService authorizationService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @BeforeEach
    void ensureOperatorProfileExists() {
        if (userProfileRepository.findById(JwtTestHelper.DEFAULT_USER_ID).isEmpty()) {
            Instant now = Instant.now();
            userProfileRepository.saveAndFlush(new UserProfileEntity(
                    JwtTestHelper.DEFAULT_USER_ID,
                    "lifecycle-operator@test.crickbro.app",
                    "Lifecycle Operator",
                    now,
                    now
            ));
        }
    }

    @Test
    void abandonedRunningJobOlderThan30MinutesBecomesFailed() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-12T10:00:00Z"));
        HistoricalIngestionService service = newService(clock, Duration.ofMinutes(30), Duration.ofHours(2), analyticsSyncService, null);
        try {
            UUID staleJobId = UUID.randomUUID();
            OffsetDateTime t0 = OffsetDateTime.now(clock);
            new TransactionTemplate(transactionManager).executeWithoutResult(st -> jdbcTemplate.update(
                    """
                    INSERT INTO ingestion_jobs (
                        id, dataset_version_id, status, source_name, files_processed,
                        matches_ingested, matches_skipped, error_message, started_at, last_heartbeat_at, completed_at
                    ) VALUES (?, NULL, 'RUNNING', 'CRICSHEET:abandoned', 2, 0, 0, NULL, ?, ?, NULL)
                    """,
                    staleJobId, t0, t0
            ));

            // At +29m: still within lease -> not reconciled
            clock.advance(Duration.ofMinutes(29));
            assertThat(service.reconcileStaleRunningJobs(Duration.ofMinutes(30))).isZero();
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM ingestion_jobs WHERE id = ?", String.class, staleJobId))
                    .isEqualTo("RUNNING");

            // At +31m: heartbeat expired -> transitions to FAILED
            clock.advance(Duration.ofMinutes(2));
            int reconciled = service.reconcileStaleRunningJobs(Duration.ofMinutes(30));
            assertThat(reconciled).isGreaterThanOrEqualTo(1);

            Map<String, Object> row = jdbcTemplate.queryForMap(
                    "SELECT status, error_message, completed_at FROM ingestion_jobs WHERE id = ?",
                    staleJobId
            );
            assertThat(row.get("status")).isEqualTo("FAILED");
            assertThat(row.get("completed_at")).isNotNull();
            assertThat(row.get("error_message").toString()).contains("stale RUNNING");
        } finally {
            service.shutdown();
        }
    }

    @Test
    void activeSingleMatchImportLongerThan30MinutesRemainsRunningAcrossConcurrentReconciliation() throws Exception {
        Instant t0 = Instant.parse("2026-12-12T11:00:00Z");
        MutableClock clock = new MutableClock(t0);
        CountDownLatch enteredSingleMatch = new CountDownLatch(1);
        CountDownLatch releaseSingleMatch = new CountDownLatch(1);
        CountDownLatch renewedAfterAdvance = new CountDownLatch(1);
        AtomicReference<UUID> activeJobIdRef = new AtomicReference<>();

        MatchAnalyticsSyncService pausingSync = new MatchAnalyticsSyncService(
                matchRepository, inningsRepository, ballEventRepository,
                matchupStatRepository, tacticalEventRepository, tacticalEventExtractor, objectMapper
        ) {
            @Override
            public void syncForMatch(UUID matchId) {
                enteredSingleMatch.countDown();
                try {
                    if (!releaseSingleMatch.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for single-match latch");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                super.syncForMatch(matchId);
            }
        };

        BiConsumer<UUID, OffsetDateTime> onHeartbeat = (jobId, persistedHeartbeatAt) -> {
            activeJobIdRef.compareAndSet(null, jobId);
            if (!persistedHeartbeatAt.toInstant().isBefore(t0.plus(Duration.ofMinutes(20)))) {
                renewedAfterAdvance.countDown();
            }
        };

        HistoricalIngestionService service = newService(
                clock, Duration.ofMinutes(30), Duration.ofMillis(15), pausingSync, onHeartbeat);
        ExecutorService pool = Executors.newFixedThreadPool(5);
        try {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String payload = validMatchJson("LongA-" + suffix, "LongB-" + suffix, suffix);

            Future<BatchImportResponse> importFuture = pool.submit(() -> CurrentUserContext.runAs(
                    JwtTestHelper.DEFAULT_USER_ID,
                    () -> service.importRawPayloads(List.of(new ImportEntry("long-" + suffix + ".json", payload)))
            ));

            // Worker is now paused mid-transaction inside the single match
            assertThat(enteredSingleMatch.await(5, TimeUnit.SECONDS)).isTrue();

            // Advance clock by 20 minutes and wait deterministically for background heartbeat renewal
            clock.advance(Duration.ofMinutes(20));
            assertThat(renewedAfterAdvance.await(5, TimeUnit.SECONDS)).isTrue();

            UUID jobId = activeJobIdRef.get();
            assertThat(jobId).isNotNull();

            // Advance another 20 minutes (total elapsed = 40 minutes > 30m stale threshold, heartbeat is 20m old)
            clock.advance(Duration.ofMinutes(20));

            // Concurrent reconciliation across 4 threads must NOT mark the healthy active job FAILED
            CountDownLatch ready = new CountDownLatch(4);
            CountDownLatch go = new CountDownLatch(1);
            Callable<Integer> reconciler = () -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                return service.reconcileStaleRunningJobs(Duration.ofMinutes(30));
            };
            List<Future<Integer>> reconFutures = List.of(
                    pool.submit(reconciler), pool.submit(reconciler),
                    pool.submit(reconciler), pool.submit(reconciler)
            );
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int totalReconciled = 0;
            for (Future<Integer> rf : reconFutures) {
                totalReconciled += rf.get(5, TimeUnit.SECONDS);
            }
            assertThat(totalReconciled).isZero();

            Map<String, Object> midRow = jdbcTemplate.queryForMap(
                    "SELECT status, completed_at, last_heartbeat_at FROM ingestion_jobs WHERE id = ?",
                    jobId
            );
            assertThat(midRow.get("status")).isEqualTo("RUNNING");
            assertThat(midRow.get("completed_at")).isNull();
            assertThat(midRow.get("last_heartbeat_at")).isNotNull();

            // Release the paused single match and verify clean completion
            releaseSingleMatch.countDown();
            BatchImportResponse response = importFuture.get(10, TimeUnit.SECONDS);
            assertThat(response.jobId()).isEqualTo(jobId);
            assertThat(response.jobStatus()).isEqualTo("COMPLETED");
            assertThat(response.importedCount()).isEqualTo(1);
            assertThat(response.skippedDuplicateCount()).isZero();
            assertThat(response.failedCount()).isZero();

            Map<String, Object> doneRow = jdbcTemplate.queryForMap(
                    "SELECT status, dataset_version_id, matches_ingested, matches_skipped, completed_at FROM ingestion_jobs WHERE id = ?",
                    jobId
            );
            assertThat(doneRow.get("status")).isEqualTo("COMPLETED");
            assertThat(doneRow.get("dataset_version_id")).isNotNull();
            assertThat(doneRow.get("matches_ingested")).isEqualTo(1);
            assertThat(doneRow.get("matches_skipped")).isEqualTo(0);
            assertThat(doneRow.get("completed_at")).isNotNull();
        } finally {
            releaseSingleMatch.countDown();
            pool.shutdownNow();
            service.shutdown();
        }
    }

    @Test
    void concurrentReconciliationSafelyReconcilesAbandonedJobOnceWithoutDeadlock() throws Exception {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-12T12:00:00Z"));
        HistoricalIngestionService service = newService(clock, Duration.ofMinutes(30), Duration.ofHours(2), analyticsSyncService, null);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            UUID abandonedId = UUID.randomUUID();
            OffsetDateTime staleTs = OffsetDateTime.now(clock).minusMinutes(45);
            new TransactionTemplate(transactionManager).executeWithoutResult(st -> jdbcTemplate.update(
                    """
                    INSERT INTO ingestion_jobs (
                        id, dataset_version_id, status, source_name, files_processed,
                        matches_ingested, matches_skipped, error_message, started_at, last_heartbeat_at, completed_at
                    ) VALUES (?, NULL, 'RUNNING', 'CRICSHEET:conc-stale', 1, 0, 0, NULL, ?, ?, NULL)
                    """,
                    abandonedId, staleTs, staleTs
            ));

            CountDownLatch ready = new CountDownLatch(4);
            CountDownLatch go = new CountDownLatch(1);
            Callable<Integer> task = () -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                return service.reconcileStaleRunningJobs(Duration.ofMinutes(30));
            };
            List<Future<Integer>> futures = List.of(
                    pool.submit(task), pool.submit(task), pool.submit(task), pool.submit(task)
            );
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int totalUpdated = 0;
            for (Future<Integer> f : futures) {
                totalUpdated += f.get(5, TimeUnit.SECONDS);
            }
            assertThat(totalUpdated).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject("SELECT status FROM ingestion_jobs WHERE id = ?", String.class, abandonedId))
                    .isEqualTo("FAILED");
        } finally {
            pool.shutdownNow();
            service.shutdown();
        }
    }

    @Test
    void failedJobCannotLaterBeFinalizedAsCompletedAndPublishesNoDatasetCoverage() throws Exception {
        Instant t0 = Instant.parse("2026-12-12T13:00:00Z");
        MutableClock clock = new MutableClock(t0);
        CountDownLatch enteredSingleMatch = new CountDownLatch(1);
        CountDownLatch releaseSingleMatch = new CountDownLatch(1);

        MatchAnalyticsSyncService pausingSync = new MatchAnalyticsSyncService(
                matchRepository, inningsRepository, ballEventRepository,
                matchupStatRepository, tacticalEventRepository, tacticalEventExtractor, objectMapper
        ) {
            @Override
            public void syncForMatch(UUID matchId) {
                enteredSingleMatch.countDown();
                try {
                    if (!releaseSingleMatch.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for single-match latch");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                super.syncForMatch(matchId);
            }
        };

        // Long heartbeat interval simulates an unresponsive/paused worker whose lease expires
        HistoricalIngestionService service = newService(
                clock, Duration.ofMinutes(30), Duration.ofHours(2), pausingSync, null);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String payload = validMatchJson("ExpireA-" + suffix, "ExpireB-" + suffix, suffix);

            Future<BatchImportResponse> future = pool.submit(() -> CurrentUserContext.runAs(
                    JwtTestHelper.DEFAULT_USER_ID,
                    () -> service.importRawPayloads(List.of(new ImportEntry("expire-" + suffix + ".json", payload)))
            ));

            assertThat(enteredSingleMatch.await(5, TimeUnit.SECONDS)).isTrue();

            // Advance past 30m without heartbeat renewal and reconcile -> job becomes FAILED
            clock.advance(Duration.ofMinutes(35));
            int reconciled = service.reconcileStaleRunningJobs(Duration.ofMinutes(30));
            assertThat(reconciled).isEqualTo(1);

            Integer datasetCountBeforeFinalize = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM dataset_versions", Integer.class);

            // Release worker -> finalization must NOT transition FAILED -> COMPLETED or create dataset coverage
            releaseSingleMatch.countDown();
            BatchImportResponse response = future.get(10, TimeUnit.SECONDS);
            assertThat(response.jobStatus()).isEqualTo("FAILED");

            Map<String, Object> jobRow = jdbcTemplate.queryForMap(
                    "SELECT status, dataset_version_id, error_message, completed_at FROM ingestion_jobs WHERE id = ?",
                    response.jobId()
            );
            assertThat(jobRow.get("status")).isEqualTo("FAILED");
            assertThat(jobRow.get("dataset_version_id")).isNull();
            assertThat(jobRow.get("completed_at")).isNotNull();
            assertThat(jobRow.get("error_message").toString()).contains("stale RUNNING");

            Integer datasetCountAfterFinalize = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM dataset_versions", Integer.class);
            assertThat(datasetCountAfterFinalize).isEqualTo(datasetCountBeforeFinalize);
        } finally {
            releaseSingleMatch.countDown();
            pool.shutdownNow();
            service.shutdown();
        }
    }

    @Test
    void completedJobCannotBeOverwrittenByFailureCleanupAndFailedImportPublishesNoCoverage() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-12T14:00:00Z"));
        HistoricalIngestionService service = newService(clock, Duration.ofMinutes(30), Duration.ofSeconds(60), analyticsSyncService, null);
        try {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String validPayload = validMatchJson("DoneA-" + suffix, "DoneB-" + suffix, suffix);

            // 1. Complete a valid import
            BatchImportResponse ok = CurrentUserContext.runAs(JwtTestHelper.DEFAULT_USER_ID, () ->
                    service.importRawPayloads(List.of(new ImportEntry("done-" + suffix + ".json", validPayload)))
            );
            assertThat(ok.jobStatus()).isEqualTo("COMPLETED");
            assertThat(ok.importedCount()).isEqualTo(1);

            Map<String, Object> beforeCleanup = jdbcTemplate.queryForMap(
                    "SELECT status, dataset_version_id, matches_ingested, matches_skipped, error_message, completed_at FROM ingestion_jobs WHERE id = ?",
                    ok.jobId()
            );
            assertThat(beforeCleanup.get("status")).isEqualTo("COMPLETED");
            assertThat(beforeCleanup.get("dataset_version_id")).isNotNull();

            // Failure cleanup invoked against a COMPLETED job must be a strict no-op
            service.failRunningJobIfUnfinished(ok.jobId(), 0, 0, "Spurious late cleanup");

            Map<String, Object> afterCleanup = jdbcTemplate.queryForMap(
                    "SELECT status, dataset_version_id, matches_ingested, matches_skipped, error_message, completed_at FROM ingestion_jobs WHERE id = ?",
                    ok.jobId()
            );
            assertThat(afterCleanup).isEqualTo(beforeCleanup);

            // 2. Failed batch (1 duplicate + 1 invalid -> 0 imported, 1 skipped, 1 failed) records a rejection-audit
            // dataset_version (cricsheet-rej-*, matches_count=0, reconciledMatchIds=[]) and publishes NO canonical matches
            Integer canonicalMatchesBeforeFail = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE canonical_archive = TRUE", Integer.class);
            BatchImportResponse failedBatch = CurrentUserContext.runAs(JwtTestHelper.DEFAULT_USER_ID, () ->
                    service.importRawPayloads(List.of(
                            new ImportEntry("done-dup-" + suffix + ".json", validPayload),
                            new ImportEntry("broken-" + suffix + ".json", "{\"invalid\":true}")
                    ))
            );
            assertThat(failedBatch.jobStatus()).isEqualTo("FAILED");
            assertThat(failedBatch.importedCount()).isZero();
            assertThat(failedBatch.skippedDuplicateCount()).isEqualTo(1);
            assertThat(failedBatch.failedCount()).isEqualTo(1);

            Map<String, Object> failedRow = jdbcTemplate.queryForMap(
                    "SELECT status, dataset_version_id, matches_ingested, matches_skipped, error_message FROM ingestion_jobs WHERE id = ?",
                    failedBatch.jobId()
            );
            assertThat(failedRow.get("status")).isEqualTo("FAILED");
            assertThat(failedRow.get("dataset_version_id")).isNotNull();
            assertThat(failedRow.get("dataset_version_id")).isNotEqualTo(beforeCleanup.get("dataset_version_id"));
            assertThat(failedRow.get("matches_ingested")).isEqualTo(0);
            assertThat(failedRow.get("matches_skipped")).isEqualTo(1);
            assertThat(failedRow.get("error_message").toString()).contains("broken-" + suffix + ".json");

            Map<String, Object> rejDs = jdbcTemplate.queryForMap(
                    "SELECT version_tag, matches_count, ball_events_count, coverage_json FROM dataset_versions WHERE id = ?",
                    failedRow.get("dataset_version_id")
            );
            assertThat(rejDs.get("version_tag").toString()).startsWith("cricsheet-rej-");
            assertThat(rejDs.get("matches_count")).isEqualTo(0);
            assertThat(rejDs.get("ball_events_count")).isEqualTo(0);
            assertThat(rejDs.get("coverage_json").toString())
                    .contains("\"jobStatus\":\"FAILED\"")
                    .contains("\"reconciledMatchIds\":[]")
                    .contains("\"reconciledMatches\":0");

            Integer canonicalMatchesAfterFail = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM matches WHERE canonical_archive = TRUE", Integer.class);
            assertThat(canonicalMatchesAfterFail).isEqualTo(canonicalMatchesBeforeFail);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void heartbeatAndSkipLockedReconciliationWorkUnderCrickbroAppRls() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + JwtTestHelper.DEFAULT_USER_ID + "', true)");

            UUID jobId = UUID.randomUUID();
            OffsetDateTime stale = OffsetDateTime.now().minusMinutes(40);
            jdbcTemplate.update(
                    """
                    INSERT INTO ingestion_jobs (
                        id, dataset_version_id, status, source_name, files_processed,
                        matches_ingested, matches_skipped, error_message, started_at, last_heartbeat_at, completed_at
                    ) VALUES (?, NULL, 'RUNNING', 'CRICSHEET:rls', 1, 0, 0, NULL, ?, ?, NULL)
                    """,
                    jobId, stale, stale
            );

            int updated = jdbcTemplate.update(
                    """
                    UPDATE ingestion_jobs j
                    SET status = 'FAILED',
                        error_message = COALESCE(NULLIF(j.error_message, ''), 'stale'),
                        completed_at = COALESCE(j.completed_at, NOW())
                    FROM (
                        SELECT id
                        FROM ingestion_jobs
                        WHERE status = 'RUNNING'
                          AND COALESCE(last_heartbeat_at, started_at) < NOW() - INTERVAL '30 minutes'
                        ORDER BY id
                        FOR UPDATE SKIP LOCKED
                    ) stale_row
                    WHERE j.id = stale_row.id
                      AND j.id = ?
                      AND j.status = 'RUNNING'
                    """,
                    jobId
            );
            assertThat(updated).isEqualTo(1);
        });
    }

    @Test
    void heartbeatListenerReportsPersistedTimestampEvenIfClockAdvancesBeforeCallback() {
        Instant t0 = Instant.parse("2026-12-12T15:00:00Z");
        MutableClock clock = new MutableClock(t0);
        AtomicReference<OffsetDateTime> observedPersistedTs = new AtomicReference<>();
        CountDownLatch enteredRenewal = new CountDownLatch(1);

        HistoricalIngestionService service = newService(
                clock, Duration.ofMinutes(30), Duration.ofHours(2), analyticsSyncService,
                (jobId, persistedAt) -> observedPersistedTs.set(persistedAt)
        );
        try {
            UUID jobId = UUID.randomUUID();
            OffsetDateTime initialTs = OffsetDateTime.ofInstant(t0, ZoneOffset.UTC);
            new TransactionTemplate(transactionManager).executeWithoutResult(st -> jdbcTemplate.update(
                    """
                    INSERT INTO ingestion_jobs (
                        id, dataset_version_id, status, source_name, files_processed,
                        matches_ingested, matches_skipped, error_message, started_at, last_heartbeat_at, completed_at
                    ) VALUES (?, NULL, 'RUNNING', 'CRICSHEET:toctou', 1, 0, 0, NULL, ?, ?, NULL)
                    """,
                    jobId, initialTs, initialTs
            ));

            // Simulate clock advancing after renewal captures t0
            Clock advanceDuringUpdateClock = new Clock() {
                private int calls = 0;

                @Override
                public ZoneId getZone() {
                    return clock.getZone();
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return clock.withZone(zone);
                }

                @Override
                public Instant instant() {
                    Instant snap = clock.instant();
                    if (calls++ == 0) {
                        clock.advance(Duration.ofMinutes(20));
                    }
                    enteredRenewal.countDown();
                    return snap;
                }
            };

            HistoricalIngestionService racingService = newService(
                    advanceDuringUpdateClock, Duration.ofMinutes(30), Duration.ofHours(2), analyticsSyncService,
                    (id, persistedAt) -> observedPersistedTs.set(persistedAt)
            );
            try {
                boolean renewed = racingService.renewJobHeartbeat(jobId, JwtTestHelper.DEFAULT_USER_ID);
                assertThat(renewed).isTrue();
                assertThat(observedPersistedTs.get()).isEqualTo(initialTs);
                assertThat(clock.instant()).isEqualTo(t0.plus(Duration.ofMinutes(20)));
            } finally {
                racingService.shutdown();
            }
        } finally {
            service.shutdown();
        }
    }

    private HistoricalIngestionService newService(
            Clock clock,
            Duration staleThreshold,
            Duration heartbeatInterval,
            MatchAnalyticsSyncService syncService,
            BiConsumer<UUID, OffsetDateTime> heartbeatListener
    ) {
        return new HistoricalIngestionService(
                cricsheetParser,
                matchRepository,
                inningsRepository,
                ballEventRepository,
                matchService,
                replayService,
                matchEngine,
                syncService,
                transactionManager,
                jdbcTemplate,
                authorizationService,
                objectMapper,
                clock,
                staleThreshold,
                heartbeatInterval,
                heartbeatListener
        );
    }

    private static String validMatchJson(String teamA, String teamB, String seed) {
        return """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["%s", "%s"],
                    "dates": ["2024-05-01"],
                    "venue": "Lifecycle Ground %s",
                    "event": { "name": "Lifecycle Cup", "match_number": 1 },
                    "season": "2024",
                    "outcome": { "winner": "%s", "by": { "runs": 3 } }
                  },
                  "innings": [
                    {
                      "team": "%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Bat A1", "non_striker": "Bat A2", "bowler": "Bowl B1", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "%s",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "Bat B1", "non_striker": "Bat B2", "bowler": "Bowl A1", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    }
                  ]
                }
                """.formatted(teamA, teamB, seed, teamA, teamA, teamB);
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;
        private final ZoneId zone;

        private MutableClock(Instant initial) {
            this(initial, ZoneOffset.UTC);
        }

        private MutableClock(Instant initial, ZoneId zone) {
            this.current = new AtomicReference<>(initial);
            this.zone = zone;
        }

        void advance(Duration delta) {
            current.updateAndGet(inst -> inst.plus(delta));
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(current.get(), zone);
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
