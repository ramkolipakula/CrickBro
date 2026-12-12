package com.crickbro.api.dto;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.BatterScore;
import com.crickbro.domain.BowlerFigures;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.InningsState;
import com.crickbro.domain.InningsStatus;
import com.crickbro.domain.MatchOutcomeType;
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
            int penaltyRuns,
            boolean declared,
            boolean forfeited,
            boolean followOn,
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
                    s.penaltyRuns(),
                    s.declared(),
                    s.forfeited(),
                    s.followOn(),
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
            MatchFormat format,
            MatchStatus status,
            MatchOutcomeType outcomeType,
            int currentInningsNumber,
            boolean followOnEnforced,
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
            InningsDto innings3,
            InningsDto innings4,
            List<InningsDto> innings,
            List<BallEventDto> recentDeliveries
    ) {
        public static MatchScoreResponse from(MatchState state) {
            InningsState current = state.currentInnings();
            Integer target = state.target();
            Integer requiredRuns = null;
            Integer ballsRemaining = null;
            if (state.format() != MatchFormat.TEST && state.currentInningsNumber() == 2 && target != null && state.oversPerInnings() != null) {
                requiredRuns = Math.max(0, target - state.innings2().totalRuns());
                ballsRemaining = Math.max(0, (state.oversPerInnings() * 6) - state.innings2().legalBalls());
            } else if (state.format() == MatchFormat.TEST && state.currentInningsNumber() == 4 && target != null) {
                requiredRuns = Math.max(0, target - state.innings(4).totalRuns());
            }

            List<BallEvent> allCurrent = current.deliveries();
            if (allCurrent.isEmpty() && state.currentInningsNumber() > 1) {
                for (int idx = state.currentInningsNumber() - 1; idx >= 1; idx--) {
                    List<BallEvent> prev = state.innings(idx).deliveries();
                    if (!prev.isEmpty()) {
                        allCurrent = prev;
                        break;
                    }
                }
            }
            int fromIndex = Math.max(0, allCurrent.size() - 12);
            List<BallEventDto> recent = allCurrent.subList(fromIndex, allCurrent.size())
                    .stream()
                    .map(BallEventDto::from)
                    .toList();

            List<InningsDto> allInnings = state.inningsList().stream().map(InningsDto::from).toList();
            InningsDto inn3 = allInnings.size() >= 3 ? allInnings.get(2) : null;
            InningsDto inn4 = allInnings.size() >= 4 ? allInnings.get(3) : null;

            return new MatchScoreResponse(
                    state.matchId(),
                    state.teamA(),
                    state.teamB(),
                    state.format(),
                    state.status(),
                    state.outcomeType(),
                    state.currentInningsNumber(),
                    state.followOnEnforced(),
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
                    allInnings.get(0),
                    allInnings.get(1),
                    inn3,
                    inn4,
                    allInnings,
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
            Integer oversPerInnings,
            MatchFormat format,
            String competition,
            String season,
            String source,
            boolean canonicalArchive,
            MatchStatus status,
            MatchOutcomeType outcomeType,
            int currentInningsNumber,
            String innings1Score,
            String innings2Score,
            String innings3Score,
            String innings4Score,
            Integer target,
            String winnerTeam,
            String resultSummary,
            Instant createdAt
    ) {
        public static MatchSummaryResponse from(MatchEntity entity, MatchState state) {
            String inn1 = state.innings1().totalRuns() + "/" + state.innings1().wickets()
                    + " (" + state.innings1().oversFormatted() + (state.innings1().declared() ? " dec" : "") + ")";
            String inn2 = formatOptionalInnings(state.innings2());
            String inn3 = state.inningsList().size() >= 3 ? formatOptionalInnings(state.innings(3)) : null;
            String inn4 = state.inningsList().size() >= 4 ? formatOptionalInnings(state.innings(4)) : null;
            return new MatchSummaryResponse(
                    entity.getId(),
                    entity.getTeamA(),
                    entity.getTeamB(),
                    entity.getBattingFirstTeam(),
                    entity.getVenue(),
                    entity.getMatchDate(),
                    entity.getOversPerInnings(),
                    entity.getFormat(),
                    entity.getCompetition(),
                    entity.getSeason(),
                    entity.getSource(),
                    entity.isCanonicalArchive(),
                    state.status(),
                    state.outcomeType(),
                    state.currentInningsNumber(),
                    inn1,
                    inn2,
                    inn3,
                    inn4,
                    state.target(),
                    state.winnerTeam() != null ? state.winnerTeam() : entity.getWinnerTeam(),
                    state.resultSummary() != null ? state.resultSummary() : entity.getResultSummary(),
                    entity.getCreatedAt()
            );
        }

        private static String formatOptionalInnings(InningsState inn) {
            if (inn.status() == InningsStatus.NOT_STARTED && inn.deliveries().isEmpty()) {
                return null;
            }
            return inn.totalRuns() + "/" + inn.wickets() + " (" + inn.oversFormatted() + (inn.declared() ? " dec" : "") + ")";
        }
    }

    public record SuperOverRoundDto(
            int superOverRound,
            int inningsNumber,
            String battingTeam,
            String bowlingTeam,
            int totalRuns,
            int wickets,
            int legalBalls,
            String overs,
            Integer targetRuns,
            List<BallEventDto> deliveries
    ) {
    }

    public record MatchDetailResponse(
            UUID matchId,
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            Integer oversPerInnings,
            MatchFormat format,
            String competition,
            String season,
            Integer daysScheduled,
            String source,
            String externalMatchId,
            boolean canonicalArchive,
            MatchStatus status,
            MatchOutcomeType outcomeType,
            int currentInningsNumber,
            boolean followOnEnforced,
            Integer target,
            String winnerTeam,
            String resultSummary,
            InningsDto innings1,
            InningsDto innings2,
            InningsDto innings3,
            InningsDto innings4,
            List<InningsDto> innings,
            List<BallEventDto> recentDeliveries,
            Instant createdAt,
            String visibility,
            boolean canModify,
            List<SuperOverRoundDto> superOvers
    ) {
        public static MatchDetailResponse from(MatchEntity entity, MatchState state) {
            return from(entity, state, false, List.of());
        }

        public static MatchDetailResponse from(MatchEntity entity, MatchState state, boolean canModify) {
            return from(entity, state, canModify, List.of());
        }

        public static MatchDetailResponse from(
                MatchEntity entity,
                MatchState state,
                boolean canModify,
                List<SuperOverRoundDto> superOvers
        ) {
            MatchScoreResponse score = MatchScoreResponse.from(state);
            return new MatchDetailResponse(
                    entity.getId(),
                    entity.getTeamA(),
                    entity.getTeamB(),
                    entity.getBattingFirstTeam(),
                    entity.getVenue(),
                    entity.getMatchDate(),
                    entity.getOversPerInnings(),
                    entity.getFormat(),
                    entity.getCompetition(),
                    entity.getSeason(),
                    entity.getDaysScheduled(),
                    entity.getSource(),
                    entity.getExternalMatchId(),
                    entity.isCanonicalArchive(),
                    state.status(),
                    state.outcomeType(),
                    state.currentInningsNumber(),
                    state.followOnEnforced(),
                    state.target(),
                    state.winnerTeam() != null ? state.winnerTeam() : entity.getWinnerTeam(),
                    state.resultSummary() != null ? state.resultSummary() : entity.getResultSummary(),
                    score.innings1(),
                    score.innings2(),
                    score.innings3(),
                    score.innings4(),
                    score.innings(),
                    score.recentDeliveries(),
                    entity.getCreatedAt(),
                    entity.getVisibility(),
                    canModify,
                    superOvers != null ? superOvers : List.of()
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
