package com.crickbro.historical;

import com.crickbro.domain.BallEvent;
import com.crickbro.domain.ExtraType;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.HistoricalTacticalEventEntity;
import com.crickbro.persistence.HistoricalTacticalEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerMatchupStatEntity;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MatchAnalyticsSyncService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallEventRepository ballEventRepository;
    private final PlayerMatchupStatRepository matchupStatRepository;
    private final HistoricalTacticalEventRepository tacticalEventRepository;
    private final TacticalEventExtractor tacticalEventExtractor;
    private final ObjectMapper objectMapper;

    public MatchAnalyticsSyncService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallEventRepository ballEventRepository,
            PlayerMatchupStatRepository matchupStatRepository,
            HistoricalTacticalEventRepository tacticalEventRepository,
            TacticalEventExtractor tacticalEventExtractor,
            ObjectMapper objectMapper
    ) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballEventRepository = ballEventRepository;
        this.matchupStatRepository = matchupStatRepository;
        this.tacticalEventRepository = tacticalEventRepository;
        this.tacticalEventExtractor = tacticalEventExtractor;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void clearAnalyticsForMatch(UUID matchId) {
        matchupStatRepository.deleteByMatchId(matchId);
        tacticalEventRepository.deleteByMatchId(matchId);
        matchupStatRepository.flush();
        tacticalEventRepository.flush();
    }

    @Transactional
    public void syncForMatch(UUID matchId) {
        MatchEntity match = matchRepository.findById(matchId).orElse(null);
        if (match == null || !match.isCanonicalArchive()) {
            return;
        }
        clearAnalyticsForMatch(matchId);

        List<BallEvent> events = ballEventRepository
                .findByMatchIdOrderByInningsNumberAscEventSequenceAsc(matchId)
                .stream()
                .map(BallEventEntity::toDomain)
                .toList();
        if (events.isEmpty()) {
            return;
        }

        // 1. Rebuild per-match batter-vs-bowler rollup
        Map<PairKey, PairAccumulator> pairs = new LinkedHashMap<>();
        for (BallEvent ev : events) {
            PairKey key = new PairKey(ev.inningsNumber(), ev.batter(), ev.bowler());
            PairAccumulator acc = pairs.computeIfAbsent(key,
                    k -> new PairAccumulator(ev.batterPlayerId(), ev.bowlerPlayerId()));
            if (acc.batterPlayerId == null && ev.batterPlayerId() != null) acc.batterPlayerId = ev.batterPlayerId();
            if (acc.bowlerPlayerId == null && ev.bowlerPlayerId() != null) acc.bowlerPlayerId = ev.bowlerPlayerId();

            acc.batterRuns += ev.batterRuns();
            if (ev.legalDelivery()) acc.legalBalls++;
            if (ev.extraType() != ExtraType.WIDE) {
                acc.ballsFaced++;
                if (ev.batterRuns() == 0) {
                    acc.dotBalls++;
                }
            }
            if (ev.batterRuns() == 4) acc.fours++;
            if (ev.batterRuns() == 6) acc.sixes++;

            if (ev.wicket() && ev.dismissalType() != null && ev.batter().equals(ev.dismissedBatter())) {
                if (ev.dismissalType().creditsBowler()) {
                    acc.dismissals++;
                    acc.dismissalKinds.merge(ev.dismissalType().name(), 1, Integer::sum);
                } else if (ev.dismissalType().countsAsTeamWicket()) {
                    acc.nonBowlerDismissals++;
                }
            }
        }

        Instant now = Instant.now();
        List<PlayerMatchupStatEntity> matchupEntities = new ArrayList<>(pairs.size());
        for (Map.Entry<PairKey, PairAccumulator> entry : pairs.entrySet()) {
            PairKey k = entry.getKey();
            PairAccumulator a = entry.getValue();
            matchupEntities.add(new PlayerMatchupStatEntity(
                    UUID.randomUUID(),
                    matchId,
                    k.inningsNumber(),
                    a.batterPlayerId,
                    a.bowlerPlayerId,
                    k.batter(),
                    k.bowler(),
                    a.batterRuns,
                    a.legalBalls,
                    a.ballsFaced,
                    a.dotBalls,
                    a.fours,
                    a.sixes,
                    a.dismissals,
                    a.nonBowlerDismissals,
                    toJson(a.dismissalKinds),
                    now
            ));
        }
        matchupStatRepository.saveAll(matchupEntities);

        // 2. Rebuild structured historical tactical events
        List<InningsEntity> inningsMeta = inningsRepository.findByMatchIdOrderByInningsNumberAsc(matchId);
        List<HistoricalTacticalEventEntity> tacticalEvents =
                tacticalEventExtractor.extractForMatch(match, inningsMeta, events);
        if (!tacticalEvents.isEmpty()) {
            tacticalEventRepository.saveAll(tacticalEvents);
        }
    }

    private String toJson(Map<String, Integer> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private record PairKey(int inningsNumber, String batter, String bowler) {
    }

    private static class PairAccumulator {
        UUID batterPlayerId;
        UUID bowlerPlayerId;
        int batterRuns;
        int legalBalls;
        int ballsFaced;
        int dotBalls;
        int fours;
        int sixes;
        int dismissals;
        int nonBowlerDismissals;
        final Map<String, Integer> dismissalKinds = new LinkedHashMap<>();

        PairAccumulator(UUID batterPlayerId, UUID bowlerPlayerId) {
            this.batterPlayerId = batterPlayerId;
            this.bowlerPlayerId = bowlerPlayerId;
        }
    }
}
