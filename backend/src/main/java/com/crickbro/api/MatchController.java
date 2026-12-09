package com.crickbro.api;

import com.crickbro.api.dto.CreateMatchRequest;
import com.crickbro.api.dto.MatchDtos.BallEventDto;
import com.crickbro.api.dto.MatchDtos.BallEventSubmissionResponse;
import com.crickbro.api.dto.MatchDtos.MatchDetailResponse;
import com.crickbro.api.dto.MatchDtos.MatchScoreResponse;
import com.crickbro.api.dto.MatchDtos.MatchSummaryResponse;
import com.crickbro.api.dto.SubmitBallEventRequest;
import com.crickbro.service.MatchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/matches")
@Tag(name = "Matches", description = "T20 match management and idempotent ball event scoring")
public class MatchController {

    private final MatchService matchService;

    public MatchController(MatchService matchService) {
        this.matchService = matchService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a new T20 match")
    public MatchDetailResponse createMatch(@Valid @RequestBody CreateMatchRequest request) {
        return matchService.createMatch(request);
    }

    @GetMapping
    @Operation(summary = "List all matches with current reconstructed scores")
    public List<MatchSummaryResponse> listMatches() {
        return matchService.listMatches();
    }

    @GetMapping("/{matchId}")
    @Operation(summary = "Get full match details including both innings and recent deliveries")
    public MatchDetailResponse getMatch(@PathVariable UUID matchId) {
        return matchService.getMatchDetail(matchId);
    }

    @GetMapping("/{matchId}/score")
    @Operation(summary = "Get current reconstructed match score")
    public MatchScoreResponse getScore(@PathVariable UUID matchId) {
        return matchService.getMatchScore(matchId);
    }

    @PostMapping("/{matchId}/events")
    @Operation(summary = "Submit a ball event idempotently")
    public BallEventSubmissionResponse submitBallEvent(
            @PathVariable UUID matchId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKeyHeader,
            @Valid @RequestBody SubmitBallEventRequest request
    ) {
        return matchService.recordBallEvent(matchId, request, idempotencyKeyHeader);
    }

    @GetMapping("/{matchId}/events")
    @Operation(summary = "List persisted ball events for a match")
    public List<BallEventDto> listBallEvents(@PathVariable UUID matchId) {
        return matchService.getMatchEvents(matchId);
    }

    @PostMapping("/{matchId}/declare")
    @Operation(summary = "Declare current innings in a Test match")
    public MatchScoreResponse declareInnings(
            @PathVariable UUID matchId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean enforceFollowOn
    ) {
        return matchService.declareCurrentInnings(matchId, enforceFollowOn);
    }

    @PostMapping("/{matchId}/follow-on")
    @Operation(summary = "Enforce follow-on after 2nd innings completes in a Test match")
    public MatchScoreResponse enforceFollowOn(@PathVariable UUID matchId) {
        return matchService.enforceFollowOn(matchId);
    }

    @PostMapping("/{matchId}/draw")
    @Operation(summary = "Conclude a Test match as a draw")
    public MatchScoreResponse concludeAsDraw(
            @PathVariable UUID matchId,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String reason
    ) {
        return matchService.concludeAsDraw(matchId, reason);
    }
}
