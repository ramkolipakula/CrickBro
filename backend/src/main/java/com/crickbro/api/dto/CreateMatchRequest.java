package com.crickbro.api.dto;

import com.crickbro.cricketdata.MatchFormat;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateMatchRequest(
        @NotBlank(message = "teamA is required")
        @Size(max = 120, message = "teamA must not exceed 120 characters")
        String teamA,

        @NotBlank(message = "teamB is required")
        @Size(max = 120, message = "teamB must not exceed 120 characters")
        String teamB,

        @NotBlank(message = "battingFirstTeam is required")
        @Size(max = 120, message = "battingFirstTeam must not exceed 120 characters")
        String battingFirstTeam,

        @Size(max = 200, message = "venue must not exceed 200 characters")
        String venue,

        LocalDate matchDate,

        @Min(value = 1, message = "oversPerInnings must be at least 1")
        @Max(value = 100, message = "oversPerInnings must not exceed 100")
        Integer oversPerInnings,

        MatchFormat format,

        @Min(value = 1, message = "daysScheduled must be at least 1")
        @Max(value = 6, message = "daysScheduled must not exceed 6")
        Integer daysScheduled
) {
    public CreateMatchRequest(
            String teamA,
            String teamB,
            String battingFirstTeam,
            String venue,
            LocalDate matchDate,
            Integer oversPerInnings
    ) {
        this(teamA, teamB, battingFirstTeam, venue, matchDate, oversPerInnings, null, null);
    }
}
