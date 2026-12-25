package com.crickbro.service;

import com.crickbro.api.dto.CreateMatchRequest;
import com.crickbro.api.dto.MatchDtos.BallEventDto;
import com.crickbro.api.dto.MatchDtos.BallEventSubmissionResponse;
import com.crickbro.api.dto.MatchDtos.MatchDetailResponse;
import com.crickbro.api.dto.MatchDtos.MatchScoreResponse;
import com.crickbro.api.dto.MatchDtos.MatchSummaryResponse;
import com.crickbro.api.dto.MatchDtos.SuperOverRoundDto;
import com.crickbro.api.dto.SubmitBallEventRequest;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.security.CurrentUserContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class MatchService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallEventRepository ballEventRepository;
    private final MatchEngine matchEngine;
    private final JdbcTemplate jdbcTemplate;

    public MatchService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchEngine matchEngine
    ) {
        this(matchRepository, inningsRepository, ballEventRepository, matchEngine, null);
    }

    @Autowired
    public MatchService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchEngine matchEngine,
            @Autowired(required = false) JdbcTemplate jdbcTemplate
    ) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.matchEngine = matchEngine;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public MatchDetailResponse createMatch(CreateMatchRequest request) {
        MatchFormat format = request.format();
        Integer overs = request.oversPerInnings();
        if (format == null) {
            format = (overs != null && overs > 20) ? MatchFormat.ODI : MatchFormat.T20;
        }
        if (format == MatchFormat.TEST) {
            overs = null;
        } else if (overs == null) {
            overs = format == MatchFormat.ODI ? 50 : 20;
        }

        MatchEntity entity = createMatchEntity(
                request.teamA(),
                request.teamB(),
                request.battingFirstTeam(),
                request.venue(),
                request.matchDate(),
                overs,
                format,
                null,
                null,
                null,
                MatchOutcomeType.IN_PROGRESS,
                null,
                null,
                "MANUAL",
                null,
                null,
                null,
                false,
                format == MatchFormat.TEST ? (request.daysScheduled() != null ? request.daysScheduled() : 5) : null
        );
        MatchState state = reconstructState(entity);
        return MatchDetailResponse.from(entity, state, canModifyMatch(entity));
    }

    @Transactional
    public MatchEntity createMatchEntity(
            String rawTeamA,
            String rawTeamB,
            String rawBattingFirst,
            String venue,
            LocalDate matchDate,
            int oversPerInnings,
            String source,
            String externalMatchId
    ) {
        MatchFormat format = oversPerInnings <= 20 ? MatchFormat.T20 : MatchFormat.ODI;
        return createMatchEntity(
                rawTeamA, rawTeamB, rawBattingFirst, venue, matchDate,
                oversPerInnings, format, null, null, null,
                MatchOutcomeType.IN_PROGRESS, null, null,
                source, externalMatchId, null, null, true, null
        );
    }

    @Transactional
    public MatchEntity createMatchEntity(
            String rawTeamA,
            String rawTeamB,
            String rawBattingFirst,
            String venue,
            LocalDate matchDate,
            Integer oversPerInnings,
            MatchFormat format,
            String competition,
            String season,
            String matchNumber,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            String resultSummary,
            String source,
            String externalMatchId,
            String cricsheetMatchId,
            String payloadSha256,
            boolean canonicalArchive,
            Integer daysScheduled
    ) {
        String teamA = rawTeamA.trim();
        String teamB = rawTeamB.trim();
        String battingFirst = rawBattingFirst.trim();

        if (teamA.equalsIgnoreCase(teamB)) {
            throw new UnsupportedCricketRuleException("teamA and teamB must be different teams");
        }
        if (!battingFirst.equals(teamA) && !battingFirst.equals(teamB)) {
            throw new UnsupportedCricketRuleException("battingFirstTeam must match either teamA or teamB");
        }

        MatchFormat resolvedFormat = format != null
                ? format
                : (oversPerInnings == null ? MatchFormat.TEST : (oversPerInnings <= 20 ? MatchFormat.T20 : MatchFormat.ODI));
        String bowlingFirst = battingFirst.equals(teamA) ? teamB : teamA;
        Instant now = Instant.now();
        UUID matchId = UUID.randomUUID();

        MatchEntity match = new MatchEntity(
                matchId,
                teamA,
                teamB,
                battingFirst,
                venue != null && !venue.isBlank() ? venue.trim() : null,
                matchDate,
                resolvedFormat == MatchFormat.TEST ? null : oversPerInnings,
                resolvedFormat,
                competition,
                season,
                matchNumber,
                outcomeType != null ? outcomeType : MatchOutcomeType.IN_PROGRESS,
                winnerTeam,
                resultSummary,
                source,
                externalMatchId,
                cricsheetMatchId,
                payloadSha256,
                canonicalArchive,
                daysScheduled,
                now,
                now
        );
        match.setCreatedByUserId(CurrentUserContext.currentUserId().orElse(null));
        match.setVisibility(canonicalArchive ? "PUBLIC" : "PRIVATE");
        matchRepository.save(match);

        inningsRepository.save(new InningsEntity(UUID.randomUUID(), matchId, 1, battingFirst, bowlingFirst, now));
        inningsRepository.save(new InningsEntity(UUID.randomUUID(), matchId, 2, bowlingFirst, battingFirst, now));
        if (resolvedFormat == MatchFormat.TEST) {
            inningsRepository.save(new InningsEntity(UUID.randomUUID(), matchId, 3, battingFirst, bowlingFirst, now));
            inningsRepository.save(new InningsEntity(UUID.randomUUID(), matchId, 4, bowlingFirst, battingFirst, now));
        }

        return match;
    }

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    @Transactional(readOnly = true)
    public List<MatchSummaryResponse> listMatches() {
        return listMatches(0, MAX_PAGE_SIZE).getContent();
    }

    @Transactional(readOnly = true)
    public Page<MatchSummaryResponse> listMatches(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Optional<UUID> userOpt = CurrentUserContext.currentUserId();
        Page<MatchEntity> matchesPage = matchRepository.findVisibleMatches(
                userOpt.isPresent(),
                userOpt.orElse(UUID.fromString("00000000-0000-0000-0000-000000000000")),
                PageRequest.of(safePage, safeSize)
        );
        if (matchesPage.isEmpty()) {
            return Page.empty(matchesPage.getPageable());
        }
        List<UUID> matchIds = matchesPage.getContent().stream().map(MatchEntity::getId).toList();
        Map<UUID, List<BallEvent>> eventsByMatch = ballEventRepository
                .findByMatchIdInOrderByMatchIdAscInningsNumberAscEventSequenceAsc(matchIds)
                .stream()
                .map(BallEventEntity::toDomain)
                .collect(Collectors.groupingBy(BallEvent::matchId));
        Map<UUID, List<InningsEntity>> inningsByMatch = inningsRepository
                .findByMatchIdInOrderByMatchIdAscInningsNumberAsc(matchIds)
                .stream()
                .collect(Collectors.groupingBy(InningsEntity::getMatchId));

        return matchesPage.map(entity -> {
            List<BallEvent> events = eventsByMatch.getOrDefault(entity.getId(), List.of());
            List<InningsEntity> inningsMeta = inningsByMatch.getOrDefault(entity.getId(), List.of());
            return MatchSummaryResponse.from(entity, reconstructStateFromData(entity, inningsMeta, events));
        });
    }

    @Transactional(readOnly = true)
    public MatchDetailResponse getMatchDetail(UUID matchId) {
        MatchEntity match = findMatchOrThrow(matchId);
        return MatchDetailResponse.from(
                match,
                reconstructState(match),
                canModifyMatch(match),
                loadReadOnlySuperOvers(matchId)
        );
    }

    private List<SuperOverRoundDto> loadReadOnlySuperOvers(UUID matchId) {
        if (jdbcTemplate == null) {
            return List.of();
        }
        record SuperOverHeader(int round, int inningsNumber, String battingTeam, String bowlingTeam, Integer targetRuns) {}
        List<SuperOverHeader> headers = jdbcTemplate.query(
                """
                SELECT super_over_round, innings_number, batting_team, bowling_team, target_runs
                FROM innings
                WHERE match_id = ? AND is_super_over = TRUE
                ORDER BY super_over_round ASC, innings_number ASC
                """,
                (rs, rowNum) -> {
                    int rawTarget = rs.getInt("target_runs");
                    Integer target = rs.wasNull() ? null : rawTarget;
                    return new SuperOverHeader(
                            rs.getInt("super_over_round"),
                            rs.getInt("innings_number"),
                            rs.getString("batting_team"),
                            rs.getString("bowling_team"),
                            target
                    );
                },
                matchId
        );
        if (headers.isEmpty()) {
            return List.of();
        }

        Map<String, List<BallEventDto>> deliveriesByKey = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT id, idempotency_key, match_id, innings_number, super_over_round, event_sequence,
                       over_number, ball_number, batter, non_striker, bowler,
                       batter_runs, extras, extra_type, total_runs, legal_delivery,
                       wicket, dismissal_type, dismissed_batter, next_batter, event_timestamp
                FROM ball_events
                WHERE match_id = ? AND is_super_over = TRUE
                ORDER BY super_over_round ASC, innings_number ASC, event_sequence ASC
                """,
                rs -> {
                    int round = rs.getInt("super_over_round");
                    int innNum = rs.getInt("innings_number");
                    String key = round + ":" + innNum;
                    String extraTypeStr = rs.getString("extra_type");
                    ExtraType extraType = extraTypeStr != null && !extraTypeStr.isBlank()
                            ? ExtraType.valueOf(extraTypeStr)
                            : ExtraType.NONE;
                    String dismissalStr = rs.getString("dismissal_type");
                    DismissalType dismissalType = dismissalStr != null && !dismissalStr.isBlank()
                            ? DismissalType.valueOf(dismissalStr)
                            : null;
                    OffsetDateTime eventOdt = rs.getObject("event_timestamp", OffsetDateTime.class);
                    BallEventDto dto = new BallEventDto(
                            rs.getObject("id", UUID.class),
                            rs.getString("idempotency_key"),
                            rs.getObject("match_id", UUID.class),
                            innNum,
                            rs.getInt("event_sequence"),
                            rs.getInt("over_number"),
                            rs.getInt("ball_number"),
                            rs.getString("batter"),
                            rs.getString("non_striker"),
                            rs.getString("bowler"),
                            rs.getInt("batter_runs"),
                            rs.getInt("extras"),
                            extraType,
                            rs.getInt("total_runs"),
                            rs.getBoolean("legal_delivery"),
                            rs.getBoolean("wicket"),
                            dismissalType,
                            rs.getString("dismissed_batter"),
                            rs.getString("next_batter"),
                            eventOdt != null ? eventOdt.toInstant() : Instant.EPOCH
                    );
                    deliveriesByKey.computeIfAbsent(key, ignored -> new ArrayList<>()).add(dto);
                },
                matchId
        );

        List<SuperOverRoundDto> rounds = new ArrayList<>(headers.size());
        for (SuperOverHeader header : headers) {
            String key = header.round + ":" + header.inningsNumber;
            List<BallEventDto> balls = deliveriesByKey.getOrDefault(key, List.of());
            int totalRuns = 0;
            int wickets = 0;
            int legalBalls = 0;
            for (BallEventDto b : balls) {
                totalRuns += b.totalRuns();
                if (b.wicket() && (b.dismissalType() == null || b.dismissalType().countsAsTeamWicket())) wickets++;
                if (b.legalDelivery()) legalBalls++;
            }
            String overs = (legalBalls / 6) + "." + (legalBalls % 6);
            rounds.add(new SuperOverRoundDto(
                    header.round,
                    header.inningsNumber,
                    header.battingTeam,
                    header.bowlingTeam,
                    totalRuns,
                    wickets,
                    legalBalls,
                    overs,
                    header.targetRuns,
                    List.copyOf(balls)
            ));
        }
        return List.copyOf(rounds);
    }

    @Transactional(readOnly = true)
    public MatchScoreResponse getMatchScore(UUID matchId) {
        MatchEntity match = findMatchOrThrow(matchId);
        return MatchScoreResponse.from(reconstructState(match));
    }

    @Transactional(readOnly = true)
    public List<BallEventDto> getMatchEvents(UUID matchId) {
        findMatchOrThrow(matchId);
        return ballEventRepository.findByMatchIdOrderByInningsNumberAscEventSequenceAsc(matchId)
                .stream()
                .map(BallEventEntity::toDomain)
                .map(BallEventDto::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<BallEventDto> getMatchEvents(UUID matchId, int page, int size) {
        findMatchOrThrow(matchId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return ballEventRepository
                .findByMatchIdOrderByInningsNumberAscEventSequenceAsc(matchId, PageRequest.of(safePage, safeSize))
                .map(BallEventEntity::toDomain)
                .map(BallEventDto::from);
    }

    @Transactional
    public BallEventSubmissionResponse recordBallEvent(
            UUID matchId,
            SubmitBallEventRequest request,
            String headerIdempotencyKey
    ) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        assertCanModifyMatch(match);

        String idempotencyKey = resolveIdempotencyKey(request.idempotencyKey(), headerIdempotencyKey);
        Optional<BallEventEntity> existing = ballEventRepository.findByMatchIdAndIdempotencyKey(matchId, idempotencyKey);
        if (existing.isPresent()) {
            MatchState currentState = reconstructState(match);
            return new BallEventSubmissionResponse(
                    true,
                    BallEventDto.from(existing.get().toDomain()),
                    MatchScoreResponse.from(currentState)
            );
        }

        MatchState currentState = reconstructState(match);
        int targetInnings = request.inningsNumber() != null
                ? request.inningsNumber()
                : currentState.currentInningsNumber();
        int nextSequence = request.eventSequence() != null
                ? request.eventSequence()
                : currentState.currentInnings().deliveries().size() + 1;

        ExtraType extraType = request.extraType() != null ? request.extraType() : ExtraType.NONE;
        BallEvent candidate = new BallEvent(
                UUID.randomUUID(),
                idempotencyKey,
                matchId,
                targetInnings,
                nextSequence,
                0,
                1,
                request.batter(),
                request.nonStriker(),
                request.bowler(),
                request.batterRuns(),
                request.extras(),
                extraType,
                request.batterRuns() + request.extras(),
                extraType.isLegalDelivery(),
                request.wicket(),
                request.dismissalType(),
                request.dismissedBatter(),
                request.nextBatter(),
                request.eventTimestamp() != null ? request.eventTimestamp() : Instant.now()
        );

        MatchState updatedState = matchEngine.apply(currentState, candidate);
        InningsState updatedInnings = updatedState.innings(targetInnings);
        BallEvent normalizedEvent = updatedInnings.deliveries().get(updatedInnings.deliveries().size() - 1);

        Instant now = Instant.now();
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(normalizedEvent, now));
        syncMatchOutcome(match, updatedState, now);

        return new BallEventSubmissionResponse(
                false,
                BallEventDto.from(normalizedEvent),
                MatchScoreResponse.from(updatedState)
        );
    }

    @Transactional
    public MatchScoreResponse declareCurrentInnings(UUID matchId, boolean enforceFollowOn) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        assertCanModifyMatch(match);
        MatchState current = reconstructState(match);
        int innNum = current.currentInningsNumber();
        MatchState updated = matchEngine.declareInnings(current, enforceFollowOn);

        inningsRepository.findByMatchIdAndInningsNumber(matchId, innNum).ifPresent(innEntity -> {
            innEntity.setDeclared(true);
            inningsRepository.save(innEntity);
        });
        if (updated.followOnEnforced()) {
            persistFollowOnInningsMetadata(matchId, updated);
        }
        syncMatchOutcome(match, updated, Instant.now());
        return MatchScoreResponse.from(updated);
    }

    @Transactional
    public MatchScoreResponse enforceFollowOn(UUID matchId) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        assertCanModifyMatch(match);
        MatchState current = reconstructState(match);
        MatchState updated = matchEngine.enforceFollowOn(current);
        persistFollowOnInningsMetadata(matchId, updated);
        syncMatchOutcome(match, updated, Instant.now());
        return MatchScoreResponse.from(updated);
    }

    @Transactional
    public MatchScoreResponse concludeAsDraw(UUID matchId, String reason) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        assertCanModifyMatch(match);
        MatchState current = reconstructState(match);
        MatchState updated = matchEngine.concludeAsDraw(current, reason);
        syncMatchOutcome(match, updated, Instant.now());
        return MatchScoreResponse.from(updated);
    }

    private void persistFollowOnInningsMetadata(UUID matchId, MatchState updated) {
        inningsRepository.findByMatchIdAndInningsNumber(matchId, 3).ifPresent(i3 -> {
            InningsState st3 = updated.innings(3);
            i3.setBattingTeam(st3.battingTeam());
            i3.setBowlingTeam(st3.bowlingTeam());
            i3.setFollowOn(true);
            inningsRepository.save(i3);
        });
        inningsRepository.findByMatchIdAndInningsNumber(matchId, 4).ifPresent(i4 -> {
            InningsState st4 = updated.innings(4);
            i4.setBattingTeam(st4.battingTeam());
            i4.setBowlingTeam(st4.bowlingTeam());
            inningsRepository.save(i4);
        });
    }

    private void syncMatchOutcome(MatchEntity match, MatchState state, Instant now) {
        if (state.status() == MatchStatus.COMPLETED) {
            match.setOutcomeType(state.outcomeType());
            match.setWinnerTeam(state.winnerTeam());
            match.setResultSummary(state.resultSummary());
        }
        match.setUpdatedAt(now);
        matchRepository.save(match);
    }

    @Transactional
    public MatchState reconstructState(UUID matchId) {
        return reconstructState(findMatchOrThrow(matchId));
    }

    public MatchState reconstructState(MatchEntity match) {
        List<InningsEntity> inningsMeta = inningsRepository.findByMatchIdOrderByInningsNumberAsc(match.getId());
        List<BallEvent> events = ballEventRepository
                .findByMatchIdOrderByInningsNumberAscEventSequenceAsc(match.getId())
                .stream()
                .map(BallEventEntity::toDomain)
                .toList();
        return reconstructStateFromData(match, inningsMeta, events);
    }

    public MatchState reconstructStateFromData(
            MatchEntity match,
            List<InningsEntity> inningsMeta,
            List<BallEvent> events
    ) {
        MatchState state = match.getFormat() == MatchFormat.TEST
                ? MatchState.initialTest(
                match.getId(), match.getTeamA(), match.getTeamB(),
                match.getBattingFirstTeam(), match.getDaysScheduled())
                : MatchState.initialLimitedOvers(
                match.getId(), match.getTeamA(), match.getTeamB(),
                match.getBattingFirstTeam(),
                match.getOversPerInnings() != null ? match.getOversPerInnings() : 20,
                match.getFormat());

        Map<Integer, InningsEntity> metaByNum = inningsMeta.stream()
                .collect(Collectors.toMap(InningsEntity::getInningsNumber, e -> e, (a, b) -> a));
        Map<Integer, List<BallEvent>> eventsByInn = events.stream()
                .collect(Collectors.groupingBy(BallEvent::inningsNumber));

        for (int innNum = 1; innNum <= state.maxInningsCount(); innNum++) {
            InningsEntity meta = metaByNum.get(innNum);
            List<BallEvent> innEvents = eventsByInn.getOrDefault(innNum, List.of());
            if (innNum == 2 && !innEvents.isEmpty()
                    && state.format() != MatchFormat.TEST
                    && state.currentInningsNumber() == 1) {
                state = matchEngine.concludeLimitedOversInnings(state, meta != null ? meta.getTargetRuns() : null);
            }
            if (innNum == 3 && meta != null && meta.isFollowOn()
                    && state.format() == MatchFormat.TEST
                    && state.currentInningsNumber() == 3 && !state.followOnEnforced()) {
                state = matchEngine.enforceFollowOn(state);
            }
            for (BallEvent ev : innEvents) {
                state = matchEngine.apply(state, ev);
            }
            if (meta != null && meta.isDeclared()
                    && state.status() != MatchStatus.COMPLETED
                    && state.currentInningsNumber() == innNum
                    && state.currentInnings().status() != InningsStatus.COMPLETED) {
                state = matchEngine.declareInnings(state, false);
            }
        }

        if (state.status() != MatchStatus.COMPLETED) {
            if (match.getOutcomeType() == MatchOutcomeType.DRAW && state.format() == MatchFormat.TEST) {
                state = matchEngine.concludeAsDraw(state, match.getResultSummary());
            } else if (match.getOutcomeType() == MatchOutcomeType.NO_RESULT) {
                state = matchEngine.concludeNoResult(state, match.getResultSummary());
            }
        }
        return state;
    }

    @Transactional
    public MatchDetailResponse publishMatch(UUID matchId) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        assertCanModifyMatch(match);
        match.setVisibility("PUBLIC");
        match.setUpdatedAt(Instant.now());
        matchRepository.save(match);
        return MatchDetailResponse.from(match, reconstructState(match), canModifyMatch(match));
    }

    public boolean canModifyMatch(MatchEntity match) {
        Optional<UUID> currentUser = CurrentUserContext.currentUserId();
        return currentUser.isPresent()
                && match.getCreatedByUserId() != null
                && currentUser.get().equals(match.getCreatedByUserId());
    }

    public MatchEntity findMatchOrThrow(UUID matchId) {
        MatchEntity match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        assertCanReadMatch(match);
        return match;
    }

    public void assertCanReadMatch(MatchEntity match) {
        if ("PUBLIC".equalsIgnoreCase(match.getVisibility())) {
            return;
        }
        Optional<UUID> currentUser = CurrentUserContext.currentUserId();
        if (currentUser.isPresent() && currentUser.get().equals(match.getCreatedByUserId())) {
            return;
        }
        throw new AccessDeniedException("You do not have access to this private match");
    }

    public void assertCanModifyMatch(MatchEntity match) {
        UUID currentUser = CurrentUserContext.requireCurrentUserId();
        if (match.getCreatedByUserId() == null || !currentUser.equals(match.getCreatedByUserId())) {
            throw new AccessDeniedException("Only the match owner can modify this match");
        }
    }

    private String resolveIdempotencyKey(String bodyKey, String headerKey) {
        if (bodyKey != null && !bodyKey.isBlank()) {
            return bodyKey.trim();
        }
        if (headerKey != null && !headerKey.isBlank()) {
            String trimmed = headerKey.trim();
            if (trimmed.length() > 160) {
                throw new IllegalArgumentException("X-Idempotency-Key must not exceed 160 characters");
            }
            return trimmed;
        }
        return UUID.randomUUID().toString();
    }
}
