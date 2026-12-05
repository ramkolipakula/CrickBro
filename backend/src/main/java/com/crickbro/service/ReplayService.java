package com.crickbro.service;

import com.crickbro.api.dto.MatchDtos.BallEventDto;
import com.crickbro.api.dto.MatchDtos.MatchScoreResponse;
import com.crickbro.api.dto.ReplayDtos.ImportCricsheetRequest;
import com.crickbro.api.dto.ReplayDtos.ReplayAction;
import com.crickbro.api.dto.ReplayDtos.ReplayControlRequest;
import com.crickbro.api.dto.ReplayDtos.ReplayMode;
import com.crickbro.api.dto.ReplayDtos.ReplayStatus;
import com.crickbro.api.dto.ReplayDtos.ReplayStatusResponse;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.ReplaySessionEntity;
import com.crickbro.persistence.ReplaySessionRepository;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ReplayService {

    private static final Logger log = LoggerFactory.getLogger(ReplayService.class);

    private final MatchRepository matchRepository;
    private final BallEventRepository ballEventRepository;
    private final ReplaySessionRepository replaySessionRepository;
    private final MatchService matchService;
    private final CricsheetParser cricsheetParser;
    private final MatchEngine matchEngine;
    private final TransactionTemplate transactionTemplate;

    private final ExecutorService executorService = Executors.newCachedThreadPool();
    private final Map<UUID, AtomicBoolean> activeRunFlags = new ConcurrentHashMap<>();

    public ReplayService(
            MatchRepository matchRepository,
            BallEventRepository ballEventRepository,
            ReplaySessionRepository replaySessionRepository,
            MatchService matchService,
            CricsheetParser cricsheetParser,
            MatchEngine matchEngine,
            PlatformTransactionManager transactionManager
    ) {
        this.matchRepository = matchRepository;
        this.ballEventRepository = ballEventRepository;
        this.replaySessionRepository = replaySessionRepository;
        this.matchService = matchService;
        this.cricsheetParser = cricsheetParser;
        this.matchEngine = matchEngine;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional
    public ReplayStatusResponse importCricsheetMatch(ImportCricsheetRequest request) {
        UUID tempId = UUID.randomUUID();
        ParsedCricsheetMatch parsed = cricsheetParser.parse(request.cricsheetJson(), tempId);

        // Fail-fast dry-run through MatchEngine before persisting match/session
        MatchState dryRunInitial = MatchState.initial(
                tempId, parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(), parsed.oversPerInnings());
        matchEngine.replay(dryRunInitial, parsed.events());

        MatchEntity match = matchService.createMatchEntity(
                parsed.teamA(),
                parsed.teamB(),
                parsed.battingFirstTeam(),
                parsed.venue(),
                parsed.matchDate(),
                parsed.oversPerInnings(),
                "CRICSHEET_REPLAY",
                request.sourceName()
        );

        ParsedCricsheetMatch bound = cricsheetParser.parse(request.cricsheetJson(), match.getId());
        Instant now = Instant.now();
        ReplaySessionEntity session = new ReplaySessionEntity(
                UUID.randomUUID(),
                match.getId(),
                ReplayStatus.READY.name(),
                ReplayMode.STEP.name(),
                250,
                0,
                bound.events().size(),
                request.sourceName() != null && !request.sourceName().isBlank()
                        ? request.sourceName().trim()
                        : "cricsheet-import.json",
                request.cricsheetJson(),
                now,
                now
        );
        replaySessionRepository.save(session);

        MatchState state = matchService.reconstructState(match);
        return toResponse(session, state, null);
    }

    public ReplayStatusResponse controlReplay(UUID matchId, ReplayControlRequest request) {
        ReplayMode mode = request.mode() != null ? request.mode() : ReplayMode.STEP;
        ReplayAction action = request.action() != null ? request.action() : defaultActionForMode(mode);
        int speedMs = request.speedMs() != null ? request.speedMs() : 250;
        int steps = request.steps() != null ? request.steps() : 1;

        if (request.cricsheetJson() != null && !request.cricsheetJson().isBlank()) {
            attachReplayPayloadToMatch(matchId, request.sourceName(), request.cricsheetJson(), mode, speedMs);
        }

        if (action == ReplayAction.PAUSE) {
            return pauseReplay(matchId);
        }
        if (action == ReplayAction.RESET) {
            return resetReplay(matchId, mode, speedMs);
        }

        if (mode == ReplayMode.DETERMINISTIC || mode == ReplayMode.FULL) {
            stopActiveLoop(matchId);
            return executeAllRemainingDeterministic(matchId, mode, speedMs);
        }

        if (mode == ReplayMode.STEP || action == ReplayAction.STEP) {
            stopActiveLoop(matchId);
            return stepReplay(matchId, steps, speedMs);
        }

        // FAST async playback
        return startFastReplay(matchId, speedMs);
    }

    @Transactional(readOnly = true)
    public ReplayStatusResponse getReplayStatus(UUID matchId) {
        MatchEntity match = matchService.findMatchOrThrow(matchId);
        ReplaySessionEntity session = replaySessionRepository.findTopByMatchIdOrderByCreatedAtDesc(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("No replay session found for match: " + matchId));

        MatchState state = matchService.reconstructState(match);
        List<BallEventEntity> existing = ballEventRepository.findByMatchIdOrderByInningsNumberAscEventSequenceAsc(matchId);
        BallEventDto lastEvent = existing.isEmpty()
                ? null
                : BallEventDto.from(existing.get(existing.size() - 1).toDomain());
        return toResponse(session, state, lastEvent);
    }

    public void attachReplayPayloadToMatch(
            UUID matchId,
            String sourceName,
            String cricsheetJson,
            ReplayMode mode,
            int speedMs
    ) {
        transactionTemplate.executeWithoutResult(tx -> {
            MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                    .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
            ParsedCricsheetMatch parsed = cricsheetParser.parse(cricsheetJson, matchId);
            MatchState dryRun = MatchState.initial(
                    matchId, match.getTeamA(), match.getTeamB(), match.getBattingFirstTeam(), match.getOversPerInnings());
            matchEngine.replay(dryRun, parsed.events());

            Instant now = Instant.now();
            ReplaySessionEntity session = replaySessionRepository.findTopByMatchIdOrderByCreatedAtDesc(matchId)
                    .orElseGet(() -> new ReplaySessionEntity(
                            UUID.randomUUID(),
                            matchId,
                            ReplayStatus.READY.name(),
                            mode.name(),
                            speedMs,
                            0,
                            parsed.events().size(),
                            sourceName,
                            cricsheetJson,
                            now,
                            now
                    ));
            session.setPayloadJson(cricsheetJson);
            session.setMode(mode.name());
            session.setSpeedMs(speedMs);
            session.setTotalEvents(parsed.events().size());
            session.setUpdatedAt(now);
            replaySessionRepository.save(session);
        });
    }

    public ReplayStatusResponse executeAllRemainingDeterministic(UUID matchId, ReplayMode mode, int speedMs) {
        return transactionTemplate.execute(tx -> advanceEventsInternal(matchId, Integer.MAX_VALUE, mode, speedMs, true));
    }

    public ReplayStatusResponse stepReplay(UUID matchId, int steps, int speedMs) {
        return transactionTemplate.execute(tx -> advanceEventsInternal(matchId, steps, ReplayMode.STEP, speedMs, false));
    }

    public ReplayStatusResponse pauseReplay(UUID matchId) {
        stopActiveLoop(matchId);
        return transactionTemplate.execute(tx -> {
            MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                    .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
            ReplaySessionEntity session = findSessionOrThrow(matchId);
            if (!ReplayStatus.COMPLETED.name().equals(session.getStatus())) {
                session.setStatus(ReplayStatus.PAUSED.name());
                session.setUpdatedAt(Instant.now());
                replaySessionRepository.save(session);
            }
            MatchState state = matchService.reconstructState(match);
            return toResponse(session, state, findLastAppliedEvent(matchId));
        });
    }

    public ReplayStatusResponse resetReplay(UUID matchId, ReplayMode mode, int speedMs) {
        stopActiveLoop(matchId);
        return transactionTemplate.execute(tx -> {
            MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                    .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
            ReplaySessionEntity session = findSessionOrThrow(matchId);
            ballEventRepository.deleteByMatchId(matchId);
            ballEventRepository.flush();

            session.setCurrentPosition(0);
            session.setStatus(ReplayStatus.READY.name());
            session.setMode(mode.name());
            session.setSpeedMs(speedMs);
            session.setErrorMessage(null);
            session.setUpdatedAt(Instant.now());
            replaySessionRepository.save(session);

            MatchState state = matchService.reconstructState(match);
            return toResponse(session, state, null);
        });
    }

    private ReplayStatusResponse startFastReplay(UUID matchId, int speedMs) {
        ReplayStatusResponse initial = transactionTemplate.execute(status -> {
            MatchEntity match = matchService.findMatchOrThrow(matchId);
            ReplaySessionEntity session = findSessionOrThrow(matchId);
            if (session.getCurrentPosition() >= session.getTotalEvents()) {
                session.setStatus(ReplayStatus.COMPLETED.name());
                session.setUpdatedAt(Instant.now());
                replaySessionRepository.save(session);
                return toResponse(session, matchService.reconstructState(match), findLastAppliedEvent(matchId));
            }
            session.setMode(ReplayMode.FAST.name());
            session.setSpeedMs(speedMs);
            session.setStatus(ReplayStatus.RUNNING.name());
            session.setErrorMessage(null);
            session.setUpdatedAt(Instant.now());
            replaySessionRepository.save(session);
            return toResponse(session, matchService.reconstructState(match), findLastAppliedEvent(matchId));
        });

        if (initial != null && initial.status() == ReplayStatus.COMPLETED) {
            return initial;
        }

        stopActiveLoop(matchId);
        AtomicBoolean runFlag = new AtomicBoolean(true);
        activeRunFlags.put(matchId, runFlag);

        int delayMs = Math.max(20, speedMs);
        executorService.submit(() -> runFastLoop(matchId, delayMs, runFlag));
        return initial;
    }

    private void runFastLoop(UUID matchId, int delayMs, AtomicBoolean runFlag) {
        try {
            while (runFlag.get()) {
                Boolean keepGoing = transactionTemplate.execute(tx -> {
                    ReplaySessionEntity session = replaySessionRepository.findTopByMatchIdOrderByCreatedAtDesc(matchId)
                            .orElse(null);
                    if (session == null || !ReplayStatus.RUNNING.name().equals(session.getStatus())) {
                        return false;
                    }
                    ReplayStatusResponse afterStep = advanceEventsInternal(
                            matchId, 1, ReplayMode.FAST, delayMs, false);
                    return afterStep.status() == ReplayStatus.RUNNING;
                });

                if (!Boolean.TRUE.equals(keepGoing) || !runFlag.get()) {
                    break;
                }
                Thread.sleep(delayMs);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("Fast replay failed for match {}", matchId, e);
            transactionTemplate.executeWithoutResult(tx -> replaySessionRepository.findTopByMatchIdOrderByCreatedAtDesc(matchId)
                    .ifPresent(session -> {
                        session.setStatus(ReplayStatus.FAILED.name());
                        session.setErrorMessage(e.getMessage());
                        session.setUpdatedAt(Instant.now());
                        replaySessionRepository.save(session);
                    }));
        } finally {
            activeRunFlags.remove(matchId, runFlag);
        }
    }

    private ReplayStatusResponse advanceEventsInternal(
            UUID matchId,
            int maxSteps,
            ReplayMode mode,
            int speedMs,
            boolean completeImmediately
    ) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        ReplaySessionEntity session = findSessionOrThrow(matchId);

        ParsedCricsheetMatch parsed = cricsheetParser.parse(session.getPayloadJson(), matchId);
        List<BallEvent> allEvents = parsed.events();

        int startPos = session.getCurrentPosition();
        int total = allEvents.size();
        session.setTotalEvents(total);
        session.setMode(mode.name());
        session.setSpeedMs(speedMs);

        MatchState state = matchService.reconstructState(match);
        java.util.Set<String> existingKeys = new java.util.HashSet<>();
        state.innings1().deliveries().forEach(e -> existingKeys.add(e.idempotencyKey()));
        state.innings2().deliveries().forEach(e -> existingKeys.add(e.idempotencyKey()));

        BallEvent lastApplied = null;
        int endPos = completeImmediately ? total : Math.min(total, startPos + maxSteps);
        Instant now = Instant.now();

        List<BallEventEntity> toPersist = new java.util.ArrayList<>();
        for (int idx = startPos; idx < endPos; idx++) {
            BallEvent candidate = allEvents.get(idx);
            if (!existingKeys.add(candidate.idempotencyKey())) {
                continue;
            }
            state = matchEngine.apply(state, candidate);
            var innState = candidate.inningsNumber() == 1 ? state.innings1() : state.innings2();
            BallEvent normalized = innState.deliveries().get(innState.deliveries().size() - 1);
            toPersist.add(BallEventEntity.fromDomain(normalized, now));
            lastApplied = normalized;
        }
        if (!toPersist.isEmpty()) {
            ballEventRepository.saveAll(toPersist);
            ballEventRepository.flush();
        }

        session.setCurrentPosition(endPos);
        if (endPos >= total) {
            session.setStatus(ReplayStatus.COMPLETED.name());
        } else if (mode == ReplayMode.FAST) {
            session.setStatus(ReplayStatus.RUNNING.name());
        } else {
            session.setStatus(ReplayStatus.PAUSED.name());
        }
        session.setUpdatedAt(now);
        replaySessionRepository.save(session);

        match.setUpdatedAt(now);
        matchRepository.save(match);

        BallEventDto lastDto = lastApplied != null ? BallEventDto.from(lastApplied) : findLastAppliedEvent(matchId);
        return toResponse(session, state, lastDto);
    }

    private ReplaySessionEntity findSessionOrThrow(UUID matchId) {
        return replaySessionRepository.findTopByMatchIdOrderByCreatedAtDesc(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Replay session not found for match: " + matchId));
    }

    private BallEventDto findLastAppliedEvent(UUID matchId) {
        List<BallEventEntity> events = ballEventRepository.findByMatchIdOrderByInningsNumberAscEventSequenceAsc(matchId);
        if (events.isEmpty()) {
            return null;
        }
        return BallEventDto.from(events.get(events.size() - 1).toDomain());
    }

    private void stopActiveLoop(UUID matchId) {
        AtomicBoolean flag = activeRunFlags.remove(matchId);
        if (flag != null) {
            flag.set(false);
        }
    }

    private static ReplayAction defaultActionForMode(ReplayMode mode) {
        return switch (mode) {
            case STEP -> ReplayAction.STEP;
            case FAST, FULL, DETERMINISTIC -> ReplayAction.START;
        };
    }

    private ReplayStatusResponse toResponse(
            ReplaySessionEntity session,
            MatchState state,
            BallEventDto lastAppliedEvent
    ) {
        double progress = session.getTotalEvents() == 0
                ? 100.0
                : Math.round((session.getCurrentPosition() * 1000.0) / session.getTotalEvents()) / 10.0;
        return new ReplayStatusResponse(
                session.getId(),
                session.getMatchId(),
                ReplayStatus.valueOf(session.getStatus()),
                ReplayMode.valueOf(session.getMode()),
                session.getSpeedMs(),
                session.getCurrentPosition(),
                session.getTotalEvents(),
                progress,
                session.getSourceName(),
                session.getErrorMessage(),
                lastAppliedEvent,
                MatchScoreResponse.from(state),
                session.getUpdatedAt()
        );
    }

    @PreDestroy
    public void shutdown() {
        activeRunFlags.values().forEach(flag -> flag.set(false));
        executorService.shutdownNow();
    }
}
