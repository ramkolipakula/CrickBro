package com.crickbro.api.dto;

import com.crickbro.domain.BallEvent;
import com.crickbro.domain.BatterScore;
import com.crickbro.domain.BowlerFigures;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.persistence.MatchEntity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class MatchDtos {

    private MatchDtos() {
    }

    public record BatterScoreDto(
            String name,
            int runs,
            int ballsFaced,
            int fours,
            int sixes,
            boolean out,
            DismissalType dismissalType
    ) {
        public static BatterScoreDto from(BatterScore s) {
            return new BatterScoreDto(s.name(), s.runs(), s.ballsFaced(), s.fours(), s.sixes(), s.out(), s.dismissalType());
        }
    }

    public record BowlerFiguresDto(
            String name,
            int legalBalls,
            String overs,
            int runsConceded,
            int wickets,
            int wides,
            int noBalls
    ) {
        public static BowlerFiguresDto from(BowlerFigures b) {
            return new BowlerFiguresDto(b.name(), b.legalBalls(), b.overs(), b.runsConceded(), b.wickets(), b.wides(), b.noBalls());
        }
    }

    public record BallEventDto(
            UUID eventId,
            String idempotencyKey,
            UUID matchId,
            int inningsNumber,
            int eventSequence,
            int overNumber,
            int ballNumber,
            String batter,
            String nonStriker,
            String bowler,
            int batterRuns,
            int extras,
            ExtraType extraType,
            int totalRuns,
            boolean legalDelivery,
            boolean wicket,
            DismissalType dismissalType,
            String dismissedBatter,
            String nextBatter,
            Instant eventTimestamp
    ) {
        public static BallEventDto from(BallEvent e) {
            return new BallEventDto(
                    e.eventId(),
                    e.idempotencyKey(),
                    e.matchId(),
                    e.inningsNumber(),
                    e.eventSequence(),
                    e.overNumber(),
                    e.ballNumber(),
                    e.batter(),
                    e.nonStriker(),
                    e.bowler(),
                    e.batterRuns(),
                    e.extras(),
                    e.extraType(),
                    e.totalRuns(),
                    e.legalDelivery(),
                    e.wicket(),
                    e.dismissalType(),
                    e.dismissedBatter(),
                    e.nextBatter(),
                    e.eventTimestamp()
            );
        }
    }

    public record InningsDto(
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            InningsStatus status,
            int totalRuns,
            int wickets,
            int legalBalls,
            String overs,
            int wides,
            int noBalls,
            int byes,
            int legByes,
            Integer targetRuns,
            String striker,
            String nonStriker,
            String currentBowler,
            List<BatterScoreDto> batters,
            List<BowlerFiguresDto> bowlers
    ) {
        public static InningsDto from(InningsState s) {
            return new InningsDto(
                    s.inningsNumber(),
                    s.battingTeam(),
                    s.bowlingTeam(),
                    s.status(),
                    s.totalRuns(),
                    s.wickets(),
                    s.legalBalls(),
                    s.oversFormatted(),
                    s.wides(),
                    s.noBalls(),
                    s.byes(),
                    s.legByes(),
                    s.targetRuns(),
                    s.striker(),
                    s.nonStriker(),
                    s.currentBowler(),
                    s.batters().values().stream().map(BatterScoreDto::from).toList(),
                    s.bowlers().values().stream().map(BowlerFiguresDto::from).toList()
            );
        }
    }

    public record MatchScoreResponse(
            UUID matchId,
            String teamA,
            String teamB,
            MatchStatus status,
            int currentInningsNumber,
            String battingTeam,
            String bowlingTeam,
            int runs,
            int wickets,
            int legalBalls,
            String overs,
            Integer target,
            Integer requiredRuns,
            Integer ballsRemaining,
            String striker,
            String nonStriker,
            String currentBowler,
            String winnerTeam,
            String resultSummary,
            InningsDto innings1,
            InningsDto innings2,
            List<BallEventDto> recentDeliveries
    ) {
        public static MatchScoreResponse from(MatchState state) {
            InningsState current = state.currentInnings();
            Integer target = state.innings2().targetRuns();
            Integer requiredRuns = null;
            Integer ballsRemaining = null;
            if (state.currentInningsNumber() == 2 && target != null) {
                requiredRuns = Math.max(0, target - state.innings2().totalRuns());
                ballsRemaining = Math.max(0, (state.oversPerInnings() * 6) - state.innings2().legalBalls());
            }

            List<BallEvent> allCurrent = current.deliveries();
            if (allCurrent.isEmpty() && state.currentInningsNumber() == 2) {
                allCurrent = state.innings1().deliveries();
            }
            int fromIndex = Math.max(0, allCurrent.size() - 12);
            List<BallEventDto> recent = allCurrent.subList(fromIndex, allCurrent.size())
                    .stream()
                    .map(BallEventDto::from)
                    .toList();

            return new MatchScoreResponse(
                    state.matchId(),
                    state.teamA(),
                    state.teamB(),
                    state.status(),
                    state.currentInningsNumber(),
                    current.battingTeam(),
                    current.bowlingTeam(),
                    current.totalRuns(),
                    current.wickets(),
                    current.legalBalls(),
                    current.oversFormatted(),
                    target,
                    requiredRuns,
                    ballsRemaining,
                    current.striker(),
                    current.nonStriker(),
                    current.currentBowler(),
                    state.winnerTeam(),
                    state.resultSummary(),
                    InningsDto.from(state.innings1()),
                    InningsDto.from(state.innings2()),
                    recent
            );
        }
    }

    public record MatchSummaryResponse(
            UUID matchId,
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            int oversPerInnings,
            String source,
            MatchStatus status,
            int currentInningsNumber,
            String innings1Score,
            String innings2Score,
            Integer target,
            String winnerTeam,
            String resultSummary,
            Instant createdAt
    ) {
        public static MatchSummaryResponse from(MatchEntity entity, MatchState state) {
            String inn1 = state.innings1().totalRuns() + "/" + state.innings1().wickets()
                    + " (" + state.innings1().oversFormatted() + ")";
            String inn2 = state.innings2().status() == InningsStatus.NOT_STARTED && state.innings2().deliveries().isEmpty()
                    ? null
                    : state.innings2().totalRuns() + "/" + state.innings2().wickets()
                    + " (" + state.innings2().oversFormatted() + ")";
            return new MatchSummaryResponse(
                    entity.getId(),
                    entity.getTeamA(),
                    entity.getTeamB(),
                    entity.getBattingFirstTeam(),
                    entity.getVenue(),
                    entity.getMatchDate(),
                    entity.getOversPerInnings(),
                    entity.getSource(),
                    state.status(),
                    state.currentInningsNumber(),
                    inn1,
                    inn2,
                    state.target(),
                    state.winnerTeam(),
                    state.resultSummary(),
                    entity.getCreatedAt()
            );
        }
    }

    public record MatchDetailResponse(
            UUID matchId,
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            int oversPerInnings,
            String source,
            String externalMatchId,
            MatchStatus status,
            int currentInningsNumber,
            Integer target,
            String winnerTeam,
            String resultSummary,
            InningsDto innings1,
            InningsDto innings2,
            List<BallEventDto> recentDeliveries,
            Instant createdAt
    ) {
        public static MatchDetailResponse from(MatchEntity entity, MatchState state) {
            MatchScoreResponse score = MatchScoreResponse.from(state);
            return new MatchDetailResponse(
                    entity.getId(),
                    entity.getTeamA(),
                    entity.getTeamB(),
                    entity.getBattingFirstTeam(),
                    entity.getVenue(),
                    entity.getMatchDate(),
                    entity.getOversPerInnings(),
                    entity.getSource(),
                    entity.getExternalMatchId(),
                    state.status(),
                    state.currentInningsNumber(),
                    state.target(),
                    state.winnerTeam(),
                    state.resultSummary(),
                    score.innings1(),
                    score.innings2(),
                    score.recentDeliveries(),
                    entity.getCreatedAt()
            );
        }
    }

    public record BallEventSubmissionResponse(
            boolean duplicate,
            BallEventDto event,
            MatchScoreResponse score
    ) {
    }
}
