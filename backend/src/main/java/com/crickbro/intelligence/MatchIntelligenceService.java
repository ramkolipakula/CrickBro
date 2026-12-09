package com.crickbro.intelligence;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.domain.MatchState;
import com.crickbro.intelligence.BowlingAllocationPredictor.AllocationPredictionResult;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.IntelligenceModels.TacticalIntelligenceReport;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.intelligence.KeyOverAnalyzer.KeyOverAnalysisResult;
import com.crickbro.service.MatchService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
public class MatchIntelligenceService {

    private final CricketDataCacheService cricketDataCacheService;
    private final MatchService matchService;
    private final BowlingQuotaCalculator quotaCalculator;
    private final BowlingAllocationPredictor allocationPredictor;
    private final KeyOverAnalyzer keyOverAnalyzer;
    private final WinProbabilityService winProbabilityService;

    public MatchIntelligenceService(
            CricketDataCacheService cricketDataCacheService,
            MatchService matchService,
            BowlingQuotaCalculator quotaCalculator,
            BowlingAllocationPredictor allocationPredictor,
            KeyOverAnalyzer keyOverAnalyzer,
            WinProbabilityService winProbabilityService
    ) {
        this.cricketDataCacheService = cricketDataCacheService;
        this.matchService = matchService;
        this.quotaCalculator = quotaCalculator;
        this.allocationPredictor = allocationPredictor;
        this.keyOverAnalyzer = keyOverAnalyzer;
        this.winProbabilityService = winProbabilityService;
    }

    public TacticalIntelligenceReport analyzeLiveMatch(String providerMatchId) {
        NormalizedMatchCentre centre = cricketDataCacheService.getMatchCentre(providerMatchId, false);
        MatchSituation situation = quotaCalculator.fromMatchCentre(centre);
        return analyzeSituation(situation);
    }

    public TacticalIntelligenceReport analyzeLocalMatch(UUID matchId) {
        MatchState state = matchService.reconstructState(matchId);
        MatchSituation situation = quotaCalculator.fromLocalMatchState(state);
        return analyzeSituationWithLocalState(state, situation);
    }

    public TacticalIntelligenceReport analyzeSituation(MatchSituation situation) {
        return analyzeSituationWithLocalState(null, situation);
    }

    private TacticalIntelligenceReport analyzeSituationWithLocalState(MatchState state, MatchSituation situation) {
        WinProbabilityReport winProb = state != null
                ? winProbabilityService.evaluateLocalState(state, situation)
                : winProbabilityService.evaluate(situation);
        AllocationPredictionResult allocation = allocationPredictor.predict(situation);
        KeyOverAnalysisResult keyOverResult = keyOverAnalyzer.analyze(situation, allocation);

        return new TacticalIntelligenceReport(
                situation.matchId(),
                situation.matchTitle(),
                situation.dataSource(),
                allocation.confidence(),
                allocation.confidenceReason(),
                winProb,
                situation.bowlers(),
                allocation.allocations(),
                keyOverResult.keyOver(),
                keyOverResult.projections(),
                keyOverResult.tacticalExplanation(),
                Instant.now()
        );
    }
}
