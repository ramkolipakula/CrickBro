package com.crickbro.service;

import com.crickbro.api.dto.CreateMatchRequest;
import com.crickbro.api.dto.MatchDtos.BallEventDto;
import com.crickbro.api.dto.MatchDtos.BallEventSubmissionResponse;
import com.crickbro.api.dto.MatchDtos.MatchDetailResponse;
import com.crickbro.api.dto.MatchDtos.MatchScoreResponse;
import com.crickbro.api.dto.MatchDtos.MatchSummaryResponse;
import com.crickbro.api.dto.SubmitBallEventRequest;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class MatchService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallEventRepository ballEventRepository;
    private final MatchEngine matchEngine;

    public MatchService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            MatchEngine matchEngine
    ) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.matchEngine = matchEngine;
    }

    @Transactional
    public MatchDetailResponse createMatch(CreateMatchRequest request) {
        MatchEntity entity = createMatchEntity(
                request.teamA(),
                request.teamB(),
                request.battingFirstTeam(),
                request.venue(),
                request.matchDate(),
                request.oversPerInnings() != null ? request.oversPerInnings() : 20,
                "MANUAL",
                null
        );
        MatchState state = reconstructState(entity);
        return MatchDetailResponse.from(entity, state);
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
        String teamA = rawTeamA.trim();
        String teamB = rawTeamB.trim();
        String battingFirst = rawBattingFirst.trim();

        if (teamA.equalsIgnoreCase(teamB)) {
            throw new UnsupportedCricketRuleException("teamA and teamB must be different teams");
        }
        if (!battingFirst.equals(teamA) && !battingFirst.equals(teamB)) {
            throw new UnsupportedCricketRuleException("battingFirstTeam must match either teamA or teamB");
        }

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
                oversPerInnings,
                source,
                externalMatchId,
                now,
                now
        );
        matchRepository.save(match);

        inningsRepository.save(new InningsEntity(UUID.randomUUID(), matchId, 1, battingFirst, bowlingFirst, now));
        inningsRepository.save(new InningsEntity(UUID.randomUUID(), matchId, 2, bowlingFirst, battingFirst, now));

        return match;
    }

    @Transactional(readOnly = true)
    public List<MatchSummaryResponse> listMatches() {
        List<MatchEntity> matches = matchRepository.findAllByOrderByCreatedAtDesc();
        if (matches.isEmpty()) {
            return List.of();
        }
        java.util.Map<UUID, List<BallEvent>> eventsByMatch = ballEventRepository
                .findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc()
                .stream()
                .map(BallEventEntity::toDomain)
                .collect(java.util.stream.Collectors.groupingBy(BallEvent::matchId));

        return matches.stream()
                .map(entity -> {
                    MatchState initial = MatchState.initial(
                            entity.getId(),
                            entity.getTeamA(),
                            entity.getTeamB(),
                            entity.getBattingFirstTeam(),
                            entity.getOversPerInnings()
                    );
                    List<BallEvent> events = eventsByMatch.getOrDefault(entity.getId(), List.of());
                    return MatchSummaryResponse.from(entity, matchEngine.replay(initial, events));
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public MatchDetailResponse getMatchDetail(UUID matchId) {
        MatchEntity match = findMatchOrThrow(matchId);
        return MatchDetailResponse.from(match, reconstructState(match));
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

    @Transactional
    public BallEventSubmissionResponse recordBallEvent(
            UUID matchId,
            SubmitBallEventRequest request,
            String headerIdempotencyKey
    ) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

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
        InningsState updatedInnings = targetInnings == 1 ? updatedState.innings1() : updatedState.innings2();
        BallEvent normalizedEvent = updatedInnings.deliveries().get(updatedInnings.deliveries().size() - 1);

        Instant now = Instant.now();
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(normalizedEvent, now));
        match.setUpdatedAt(now);
        matchRepository.save(match);

        return new BallEventSubmissionResponse(
                false,
                BallEventDto.from(normalizedEvent),
                MatchScoreResponse.from(updatedState)
        );
    }

    @Transactional
    public MatchState reconstructState(UUID matchId) {
        return reconstructState(findMatchOrThrow(matchId));
    }

    public MatchState reconstructState(MatchEntity match) {
        MatchState initial = MatchState.initial(
                match.getId(),
                match.getTeamA(),
                match.getTeamB(),
                match.getBattingFirstTeam(),
                match.getOversPerInnings()
        );
        List<BallEvent> events = ballEventRepository
                .findByMatchIdOrderByInningsNumberAscEventSequenceAsc(match.getId())
                .stream()
                .map(BallEventEntity::toDomain)
                .toList();
        return matchEngine.replay(initial, events);
    }

    public MatchEntity findMatchOrThrow(UUID matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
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
