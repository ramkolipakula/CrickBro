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
        this.cricsheetParser = cricsheetParser;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.matchService = matchService;
        this.replayService = replayService;
        this.matchEngine = matchEngine;
        this.analyticsSyncService = analyticsSyncService;
        this.transactionTemplate = new TransactionTemplate(txManager);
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

        return new BatchImportResponse(imported, skippedDuplicates, failed, List.copyOf(importedMatches), List.copyOf(errors));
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
                entities.size(),
                match.getResultSummary()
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
            String resultSummary
    ) {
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
