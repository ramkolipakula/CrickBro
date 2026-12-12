package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.service.CricsheetParser;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.MatchService;
import com.crickbro.service.ReplayService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
public class HistoricalIngestionService {

    private static final int MAX_ENTRIES_PER_BATCH = 250;
    private static final long MAX_JSON_BYTES = 5L * 1024 * 1024;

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
                matchService, replayService, matchEngine, analyticsSyncService, txManager, null);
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
            @Autowired(required = false) JdbcTemplate jdbcTemplate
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
    }

    public BatchImportResponse importFiles(MultipartFile[] files) throws IOException {
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("At least one Cricsheet .json or .zip file is required");
        }

        List<ImportEntry> entries = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file.isEmpty()) continue;
            String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.json";
            if (name.toLowerCase().endsWith(".zip")) {
                extractZipEntries(file, entries);
            } else {
                if (file.getSize() > MAX_JSON_BYTES) {
                    throw new IllegalArgumentException("File exceeds 5MB limit: " + name);
                }
                entries.add(new ImportEntry(name, new String(file.getBytes(), StandardCharsets.UTF_8)));
            }
            if (entries.size() > MAX_ENTRIES_PER_BATCH) {
                throw new IllegalArgumentException("Batch upload exceeds maximum of " + MAX_ENTRIES_PER_BATCH + " matches");
            }
        }

        return importRawPayloads(entries);
    }

    public BatchImportResponse importRawPayloads(List<ImportEntry> entries) {
        int imported = 0;
        int skippedDuplicates = 0;
        int failed = 0;
        List<ImportedMatchSummary> importedMatches = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (ImportEntry entry : entries) {
            try {
                SingleImportOutcome outcome = transactionTemplate.execute(tx -> importSingleCanonicalMatch(entry.sourceName(), entry.jsonContent()));
                if (outcome != null) {
                    if (outcome.duplicate()) {
                        skippedDuplicates++;
                    } else {
                        imported++;
                        importedMatches.add(outcome.summary());
                    }
                }
            } catch (Exception ex) {
                failed++;
                errors.add(entry.sourceName() + ": " + ex.getMessage());
            }
        }

        BatchImportResponse response = new BatchImportResponse(imported, skippedDuplicates, failed, List.copyOf(importedMatches), List.copyOf(errors));
        recordDatasetVersionAndJob(entries, response);
        return response;
    }

    private void recordDatasetVersionAndJob(List<ImportEntry> entries, BatchImportResponse response) {
        if (jdbcTemplate == null || entries.isEmpty()) {
            return;
        }
        StringBuilder manifestInput = new StringBuilder();
        for (ImportEntry e : entries) {
            manifestInput.append(CricsheetParser.computeSha256(e.jsonContent())).append('|');
        }
        String manifestSha = CricsheetParser.computeSha256(manifestInput.toString());
        String versionTag = "cricsheet-" + manifestSha.substring(0, 12);
        int totalEvents = response.importedMatches().stream().mapToInt(ImportedMatchSummary::deliveriesCount).sum();
        int totalSuperOverInnings = response.importedMatches().stream().mapToInt(ImportedMatchSummary::superOverInningsCount).sum();
        String coverageJson = String.format(
                "{\"imported\":%d,\"skippedDuplicates\":%d,\"failed\":%d,\"events\":%d,\"superOverInnings\":%d}",
                response.importedCount(), response.skippedDuplicateCount(), response.failedCount(), totalEvents, totalSuperOverInnings
        );
        java.time.OffsetDateTime now = java.time.OffsetDateTime.now();
        UUID datasetId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, coverage_json, created_at)
                VALUES (?, ?, 'CRICSHEET', ?, ?, ?, ?, ?, ?)
                ON CONFLICT (version_tag) DO UPDATE SET
                    matches_count = dataset_versions.matches_count + EXCLUDED.matches_count,
                    ball_events_count = dataset_versions.ball_events_count + EXCLUDED.ball_events_count,
                    super_over_innings_count = dataset_versions.super_over_innings_count + EXCLUDED.super_over_innings_count,
                    coverage_json = EXCLUDED.coverage_json
                """,
                datasetId, versionTag, manifestSha, response.importedCount(), totalEvents, totalSuperOverInnings, coverageJson, now
        );
        UUID resolvedDatasetId = jdbcTemplate.queryForObject(
                "SELECT id FROM dataset_versions WHERE version_tag = ?",
                UUID.class,
                versionTag
        );
        jdbcTemplate.update(
                """
                INSERT INTO ingestion_jobs (id, dataset_version_id, status, source_name, files_processed, matches_ingested, matches_skipped, error_message, started_at, completed_at)
                VALUES (?, ?, ?, 'CRICSHEET', ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                resolvedDatasetId,
                response.failedCount() > 0 && response.importedCount() == 0 ? "FAILED" : "COMPLETED",
                entries.size(),
                response.importedCount(),
                response.skippedDuplicateCount(),
                response.errors().isEmpty() ? null : String.join("; ", response.errors()),
                now,
                now
        );
    }

    private SingleImportOutcome importSingleCanonicalMatch(String sourceName, String jsonContent) {
        UUID tempId = UUID.randomUUID();
        ParsedCricsheetMatch parsed = cricsheetParser.parse(jsonContent, tempId);

        Optional<MatchEntity> existing = matchRepository.findFirstByPayloadSha256AndCanonicalArchiveTrue(parsed.payloadSha256());
        if (existing.isPresent()) {
            return new SingleImportOutcome(true, null);
        }

        // Validate full replayability through MatchEngine before persisting
        replayService.dryRunParsedMatch(tempId, parsed);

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
                parsed.resultSummary(),
                "CRICSHEET_ARCHIVE",
                sourceName,
                null,
                parsed.payloadSha256(),
                true,
                parsed.daysScheduled()
        );

        Map<String, UUID> playerIds = replayService.registerPlayersForParsedMatch(parsed);
        linkCanonicalMetadata(match.getId(), parsed);
        ParsedCricsheetMatch bound = cricsheetParser.parse(jsonContent, match.getId());

        MatchState working = parsed.format() == MatchFormat.TEST
                ? MatchState.initialTest(match.getId(), parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(), parsed.daysScheduled())
                : MatchState.initialLimitedOvers(match.getId(), parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(),
                parsed.oversPerInnings() != null ? parsed.oversPerInnings() : 20, parsed.format());

        Instant now = Instant.now();
        List<BallEventEntity> entities = new ArrayList<>(bound.events().size());
        for (BallEvent ev : bound.events()) {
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
            entities.add(BallEventEntity.fromDomain(normalized, now));
        }

        ballEventRepository.saveAll(entities);
        ballEventRepository.flush();

        persistSuperOverInningsAndEvents(match.getId(), bound, playerIds, now);

        if (working.status() == MatchStatus.COMPLETED) {
            match.setOutcomeType(working.outcomeType());
            match.setWinnerTeam(working.winnerTeam());
            match.setResultSummary(working.resultSummary());
        } else if (parsed.outcomeType() != MatchOutcomeType.IN_PROGRESS) {
            match.setOutcomeType(parsed.outcomeType());
            match.setWinnerTeam(parsed.winnerTeam());
            match.setResultSummary(parsed.resultSummary());
        }
        match.setUpdatedAt(now);
        matchRepository.save(match);

        analyticsSyncService.syncForMatch(match.getId());

        return new SingleImportOutcome(false, new ImportedMatchSummary(
                match.getId(),
                match.getTeamA() + " vs " + match.getTeamB(),
                match.getFormat(),
                entities.size() + bound.superOverDeliveries().size(),
                match.getResultSummary(),
                bound.superOverInningsMetadata().size()
        ));
    }

    private void extractZipEntries(MultipartFile zipFile, List<ImportEntry> out) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(zipFile.getInputStream(), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if (name.contains("..") || name.startsWith("__MACOSX") || !name.toLowerCase().endsWith(".json")) {
                    continue;
                }
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                long total = 0;
                int read;
                while ((read = zis.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_JSON_BYTES) {
                        throw new IllegalArgumentException("Zip entry exceeds 5MB limit: " + name);
                    }
                    baos.write(buffer, 0, read);
                }
                out.add(new ImportEntry(name, baos.toString(StandardCharsets.UTF_8)));
                if (out.size() > MAX_ENTRIES_PER_BATCH) {
                    throw new IllegalArgumentException("Zip archive exceeds maximum batch size of " + MAX_ENTRIES_PER_BATCH + " matches");
                }
            }
        }
    }

    public record ImportEntry(String sourceName, String jsonContent) {
    }

    private record SingleImportOutcome(boolean duplicate, ImportedMatchSummary summary) {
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

    private void persistSuperOverInningsAndEvents(
            UUID matchId,
            ParsedCricsheetMatch bound,
            Map<String, UUID> playerIds,
            Instant now
    ) {
        if (jdbcTemplate == null || bound.superOverInningsMetadata().isEmpty()) {
            return;
        }
        java.time.OffsetDateTime ts = java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC);
        for (ParsedInningsMeta meta : bound.superOverInningsMetadata()) {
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

        for (CricsheetParser.ParsedSuperOverEvent so : bound.superOverDeliveries()) {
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
                        is_super_over, super_over_round
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, ?)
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
                    so.superOverRound()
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
                "UPDATE matches SET team_a_id = ?, team_b_id = ?, venue_id = ?, competition_id = ?, season_id = ? WHERE id = ?",
                teamAId, teamBId, venueId, compId, seasonId, matchId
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
            int importedCount,
            int skippedDuplicateCount,
            int failedCount,
            List<ImportedMatchSummary> importedMatches,
            List<String> errors
    ) {
    }
}
