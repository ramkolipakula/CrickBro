package com.crickbro.intelligence;

import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Intelligence", description = "CrickBro probabilistic tactical analysis, bowling quotas, key over detection, and win probability")
public class IntelligenceController {

    private final MatchIntelligenceService intelligenceService;

    public IntelligenceController(MatchIntelligenceService intelligenceService) {
        this.intelligenceService = intelligenceService;
    }

    @GetMapping("/live-matches/{matchId}/intelligence")
    @Operation(summary = "Analyze a live provider match situation")
    public TacticalIntelligenceReport analyzeLiveMatch(@PathVariable String matchId) {
        return intelligenceService.analyzeLiveMatch(matchId);
    }

    @GetMapping("/matches/{matchId}/intelligence")
    @Operation(summary = "Analyze a local/replayed match situation")
    public TacticalIntelligenceReport analyzeLocalMatch(@PathVariable UUID matchId) {
        return intelligenceService.analyzeLocalMatch(matchId);
    }
}
