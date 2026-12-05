package com.crickbro.cricketdata;

import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBallEntry;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/live-matches")
@Tag(name = "Live Matches", description = "Normalized live, upcoming, and recent cricket data via server-side provider integration")
public class LiveMatchController {

    private final CricketDataCacheService cacheService;

    public LiveMatchController(CricketDataCacheService cacheService) {
        this.cacheService = cacheService;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Discover live, upcoming, and recently completed matches")
    public LiveDashboardResponse getDashboard(@RequestParam(defaultValue = "false") boolean refresh) {
        return cacheService.getDashboard(refresh);
    }

    @GetMapping("/{matchId}")
    @Operation(summary = "Get live match centre details including scorecard, bowling quotas, and recent deliveries")
    public NormalizedMatchCentre getMatchCentre(
            @PathVariable String matchId,
            @RequestParam(defaultValue = "false") boolean refresh
    ) {
        return cacheService.getMatchCentre(matchId, refresh);
    }

    @GetMapping("/{matchId}/ball-by-ball")
    @Operation(summary = "Get normalized ball-by-ball entries for a live match when available from provider")
    public List<NormalizedBallEntry> getBallByBall(@PathVariable String matchId) {
        return cacheService.getBallByBall(matchId);
    }
}
