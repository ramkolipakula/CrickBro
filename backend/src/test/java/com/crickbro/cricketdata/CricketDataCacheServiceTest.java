package com.crickbro.cricketdata;

import com.crickbro.cricketdata.CricketDataProvider.ProviderResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.FreshnessStatus;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class CricketDataCacheServiceTest {

    private final CricketApiProperties configuredProps = new CricketApiProperties(
            "cricketdata", "https://api.cricapi.com/v1", "real-key",
            2000, 4000, 30000, 300000, 180000, 15000, 60000
    );

    @Test
    void unconfiguredApiKeyReturnsClearNoticeWithoutFakeMatches() {
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(false);
        when(provider.providerName()).thenReturn("cricketdata");

        CricketDataCacheService cacheService = new CricketDataCacheService(provider, configuredProps);
        LiveDashboardResponse dashboard = cacheService.getDashboard(false);

        assertThat(dashboard.configured()).isFalse();
        assertThat(dashboard.freshnessStatus()).isEqualTo(FreshnessStatus.UNCONFIGURED);
        assertThat(dashboard.providerNotice()).contains("CRICKET_API_KEY");
        assertThat(dashboard.liveMatches()).isEmpty();
        assertThat(dashboard.upcomingMatches()).isEmpty();
        assertThat(dashboard.recentMatches()).isEmpty();
    }

    @Test
    void preservesValidCachedMatchesWhenProviderLaterFailsOrRateLimits() {
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");

        NormalizedMatchSummary liveMatch = new NormalizedMatchSummary(
                "m1", "India vs Australia", MatchFormat.T20, "Border-Gavaskar T20", "s1",
                List.of(), "MCG", Instant.now(), "Live", DiscoveryCategory.LIVE,
                List.of(), true, false, "PROVIDER_LIVE");

        when(provider.getLiveMatches()).thenReturn(ProviderResponse.ok(List.of(liveMatch), 1, 100, null))
                .thenThrow(new ProviderRateLimitException("Rate limit exceeded"));
        when(provider.getRecentMatches()).thenReturn(ProviderResponse.ok(List.of(), 2, 100, null))
                .thenThrow(new ProviderRateLimitException("Rate limit exceeded"));
        when(provider.getUpcomingMatches()).thenReturn(ProviderResponse.ok(List.of(), 3, 100, null));

        CricketDataCacheService cacheService = new CricketDataCacheService(provider, configuredProps);

        LiveDashboardResponse initial = cacheService.getDashboard(true);
        assertThat(initial.freshnessStatus()).isEqualTo(FreshnessStatus.FRESH);
        assertThat(initial.liveMatches()).hasSize(1);

        // Trigger refresh failure -> cached live match MUST be preserved
        cacheService.refreshLiveAndRecent();
        LiveDashboardResponse afterFailure = cacheService.getDashboard(false);
        assertThat(afterFailure.freshnessStatus()).isEqualTo(FreshnessStatus.RATE_LIMITED);
        assertThat(afterFailure.liveMatches()).hasSize(1);
        assertThat(afterFailure.liveMatches().get(0).matchId()).isEqualTo("m1");
    }

    @Test
    void redactsConfiguredApiKeyFromProviderNoticeOnFailure() {
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");
        when(provider.getLiveMatches()).thenThrow(new ProviderException(
                "Transient error calling https://api.cricapi.com/v1/currentMatches?apikey=real-key&offset=0",
                503
        ));
        when(provider.getUpcomingMatches()).thenReturn(ProviderResponse.ok(List.of(), 1, 100, null));

        CricketDataCacheService cacheService = new CricketDataCacheService(provider, configuredProps);
        LiveDashboardResponse dashboard = cacheService.getDashboard(true);

        assertThat(dashboard.freshnessStatus()).isEqualTo(FreshnessStatus.PROVIDER_ERROR);
        assertThat(dashboard.providerNotice()).doesNotContain("real-key");
        assertThat(dashboard.providerNotice()).contains("[REDACTED]");
    }
}
