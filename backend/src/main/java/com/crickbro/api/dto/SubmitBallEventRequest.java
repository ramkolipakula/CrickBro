package com.crickbro.api.dto;

import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record SubmitBallEventRequest(
        @Size(max = 160, message = "idempotencyKey must not exceed 160 characters")
        String idempotencyKey,
        Integer inningsNumber,
        Integer eventSequence,

        @NotBlank(message = "batter is required")
        @Size(max = 120, message = "batter must not exceed 120 characters")
        String batter,

        @NotBlank(message = "nonStriker is required")
        @Size(max = 120, message = "nonStriker must not exceed 120 characters")
        String nonStriker,

        @NotBlank(message = "bowler is required")
        @Size(max = 120, message = "bowler must not exceed 120 characters")
        String bowler,

        @Min(value = 0, message = "batterRuns cannot be negative")
        @Max(value = 6, message = "batterRuns cannot exceed 6")
        int batterRuns,

        @Min(value = 0, message = "extras cannot be negative")
        int extras,

        ExtraType extraType,
        boolean wicket,
        DismissalType dismissalType,
        @Size(max = 120, message = "dismissedBatter must not exceed 120 characters")
        String dismissedBatter,
        @Size(max = 120, message = "nextBatter must not exceed 120 characters")
        String nextBatter,
        Instant eventTimestamp
) {
}
