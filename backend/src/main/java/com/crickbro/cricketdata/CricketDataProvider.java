package com.crickbro.cricketdata;

import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBallEntry;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;

import java.util.List;
import java.util.Map;

public interface CricketDataProvider {

    String providerName();

    boolean isConfigured();

    ProviderResponse<List<NormalizedMatchSummary>> getLiveMatches();

    ProviderResponse<List<NormalizedMatchSummary>> getUpcomingMatches();

    ProviderResponse<List<NormalizedMatchSummary>> getRecentMatches();

    ProviderResponse<NormalizedMatchSummary> getMatchDetails(String matchId);

    ProviderResponse<NormalizedMatchCentre> getLiveScore(String matchId);

    ProviderResponse<List<NormalizedBallEntry>> getBallByBall(String matchId);

    ProviderResponse<Map<String, List<String>>> getPlayingXI(String matchId);

    record ProviderResponse<T>(
            T data,
            Integer hitsToday,
            Integer hitsLimit,
            boolean rateLimited,
            String notice
    ) {
        public static <T> ProviderResponse<T> ok(T data, Integer hitsToday, Integer hitsLimit, String notice) {
            return new ProviderResponse<>(data, hitsToday, hitsLimit, false, notice);
        }
    }
}
