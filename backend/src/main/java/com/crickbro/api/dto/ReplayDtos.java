package com.crickbro.api.dto;

import com.crickbro.api.dto.MatchDtos.BallEventDto;
import com.crickbro.api.dto.MatchDtos.MatchScoreResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class ReplayDtos {

    private ReplayDtos() {
    }

    public enum ReplayMode {
        STEP,
        FAST,
        FULL,
        DETERMINISTIC
    }

    public enum ReplayAction {
        START,
        PAUSE,
        STEP,
        RESET
    }

    public enum ReplayStatus {
        READY,
        RUNNING,
        PAUSED,
        COMPLETED,
        FAILED
    }

    public record ImportCricsheetRequest(
            @Size(max = 160) String sourceName,
            @NotBlank(message = "cricsheetJson is required")
            String cricsheetJson
    ) {
    }

    public record ReplayControlRequest(
            ReplayMode mode,
            ReplayAction action,
            @Min(value = 0, message = "speedMs must be >= 0")
            @Max(value = 5000, message = "speedMs must be <= 5000")
            Integer speedMs,
            @Min(value = 1, message = "steps must be >= 1")
            @Max(value = 300, message = "steps must be <= 300")
            Integer steps,
            @Size(max = 160) String sourceName,
            String cricsheetJson
    ) {
    }

    public record ReplayStatusResponse(
            UUID sessionId,
            UUID matchId,
            ReplayStatus status,
            ReplayMode mode,
            int speedMs,
            int currentPosition,
            int totalEvents,
            double progressPercent,
            String sourceName,
            String errorMessage,
            BallEventDto lastAppliedEvent,
            MatchScoreResponse score,
            Instant updatedAt
    ) {
    }
}
