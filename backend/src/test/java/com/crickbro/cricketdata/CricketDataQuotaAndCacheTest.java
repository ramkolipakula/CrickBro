package com.crickbro.cricketdata;

import com.crickbro.cricketdata.CricketDataProvider.ProviderResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.FreshnessStatus;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CricketDataQuotaAndCacheTest {

    @Test
    void scheduledPollingFailsClosedWhenPollingDisabledOrQuotaUnconfigured() {
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");

        // Case 1: pollingEnabled = false (production default)
        CricketApiProperties prodOff = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                false, 500, 50, 250
        );
        CricketDataCacheService serviceOff = new CricketDataCacheService(provider, prodOff, new CricketDataQuotaTracker());
        serviceOff.scheduledLiveRefresh();
        serviceOff.scheduledUpcomingRefresh();
        verify(provider, never()).getLiveMatches();
        verify(provider, never()).getUpcomingMatches();

        // Case 2: pollingEnabled = true, but dailyHardLimit = 0 (missing quota budget -> fail closed)
        CricketApiProperties missingQuota = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                true, 0, 20, 250
        );
        CricketDataCacheService serviceNoQuota = new CricketDataCacheService(provider, missingQuota, new CricketDataQuotaTracker());
        serviceNoQuota.scheduledLiveRefresh();
        serviceNoQuota.scheduledUpcomingRefresh();
        verify(provider, never()).getLiveMatches();
        verify(provider, never()).getUpcomingMatches();
    }

    @Test
    void backgroundPollingStopsAtReserveThresholdWhilePreservingStaleCache() {
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");

        NormalizedMatchSummary m1 = summary("m1");
        when(provider.getLiveMatches()).thenReturn(ProviderResponse.ok(List.of(m1), 1, 10, null));
        when(provider.getRecentMatches()).thenReturn(ProviderResponse.ok(List.of(), 2, 10, null));
        when(provider.getUpcomingMatches()).thenReturn(ProviderResponse.ok(List.of(), 3, 10, null));

        // Hard limit 5, reserve 2 -> background polling stops once count >= 3
        CricketApiProperties props = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                true, 5, 2, 250
        );
        CricketDataQuotaTracker tracker = new CricketDataQuotaTracker();
        CricketDataCacheService service = new CricketDataCacheService(provider, props, tracker);

        service.scheduledLiveRefresh(); // 2 outbound calls (live + recent), count=2, provider hitsToday=2
        service.scheduledUpcomingRefresh(); // 1 outbound call, count=3 >= (5-2), background polling must now stop!
        service.scheduledLiveRefresh(); // blocked by reserve ceiling

        verify(provider, Mockito.times(1)).getLiveMatches();
        verify(provider, Mockito.times(1)).getUpcomingMatches();

        // On-demand getMatchCentre still has 2 reserved hits up to hard limit 5
        when(provider.getLiveScore("m1")).thenReturn(ProviderResponse.ok(matchCentre("m1"), 4, 10, null));
        when(provider.getLiveScore("m2")).thenReturn(ProviderResponse.ok(matchCentre("m2"), 5, 10, null));
        assertThat(service.getMatchCentre("m1", false).summary().matchId()).isEqualTo("m1");
        assertThat(service.getMatchCentre("m2", false).summary().matchId()).isEqualTo("m2");

        // Now hard limit 5 is reached: uncached match m3 fails with ProviderRateLimitException,
        // while cached match m1 serves stale cache with RATE_LIMITED status
        assertThatThrownBy(() -> service.getMatchCentre("m3", false))
                .isInstanceOf(ProviderRateLimitException.class);
        NormalizedMatchCentre cachedM1 = service.getMatchCentre("m1", true);
        assertThat(cachedM1.freshnessStatus()).isEqualTo(FreshnessStatus.RATE_LIMITED);
        assertThat(cachedM1.summary().matchId()).isEqualTo("m1");

        // Dashboard also preserves cached live matches without outbound calls
        LiveDashboardResponse dash = service.getDashboard(true);
        assertThat(dash.liveMatches()).hasSize(1);
    }

    @Test
    void countsActualOutboundAttemptsIncludingRetriesAndFailures() {
        CricketApiProperties props = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                true, 10, 2, 250
        );
        CricketDataQuotaTracker tracker = new CricketDataQuotaTracker();

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        // getLiveMatches allows 1 retry (2 attempts): fail first 500, succeed second
        server.expect(once(), requestTo("/currentMatches?apikey=real-key&offset=0"))
                .andRespond(withServerError());
        server.expect(once(), requestTo("/currentMatches?apikey=real-key&offset=0"))
                .andRespond(withSuccess("{\"status\":\"success\",\"data\":[],\"info\":{\"hitsToday\":2,\"hitsLimit\":100}}", MediaType.APPLICATION_JSON));

        CricketDataOrgProvider realProvider = new CricketDataOrgProvider(props, builder.build(), new ObjectMapper(), tracker);
        realProvider.getLiveMatches();

        assertThat(tracker.getOutboundAttemptsToday()).isEqualTo(2);
        server.verify();
    }

    @Test
    void boundedMatchCentreCacheEvictsDeterministicallyUnderConcurrency() throws Exception {
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");
        when(provider.getLiveScore(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            return ProviderResponse.ok(matchCentre(id), 1, 1000, null);
        });

        CricketApiProperties props = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                false, 1000, 50, 5
        );
        CricketDataCacheService service = new CricketDataCacheService(provider, props, new CricketDataQuotaTracker());

        int threads = 8;
        int requestsPerThread = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int tid = t;
            tasks.add(() -> {
                startGate.await();
                for (int i = 0; i < requestsPerThread; i++) {
                    service.getMatchCentre("match-" + ((tid * requestsPerThread + i) % 15), false);
                }
                return null;
            });
        }
        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(pool.submit(task));
        }
        startGate.countDown();
        for (Future<Void> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(service.getMatchCentreCacheSize()).isLessThanOrEqualTo(5);
    }

    @Test
    void concurrentQuotaReservationsAcrossMultipleSimulatedInstancesEnforceGlobalLimit() throws Exception {
        CricketDataCoordinationStore.InMemorySharedStore sharedStore = new CricketDataCoordinationStore.InMemorySharedStore();
        CricketApiProperties props = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                false, 6, 0, 250, "shared", 45L
        );

        AtomicInteger providerCalls = new AtomicInteger(0);
        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");
        when(provider.getLiveScore(anyString())).thenAnswer(inv -> {
            int callNo = providerCalls.incrementAndGet();
            return ProviderResponse.ok(matchCentre(inv.getArgument(0)), callNo, 100, null);
        });

        CricketDataCacheService replicaA = new CricketDataCacheService(
                provider, props, new CricketDataQuotaTracker(sharedStore, Clock.systemUTC(), "replica-A"));
        CricketDataCacheService replicaB = new CricketDataCacheService(
                provider, props, new CricketDataQuotaTracker(sharedStore, Clock.systemUTC(), "replica-B"));

        int totalThreads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < totalThreads; i++) {
            final int idx = i;
            final CricketDataCacheService target = (i % 2 == 0) ? replicaA : replicaB;
            futures.add(pool.submit(() -> {
                startGate.await();
                try {
                    target.getMatchCentre("global-m-" + idx, false);
                    succeeded.incrementAndGet();
                } catch (ProviderRateLimitException ex) {
                    rejected.incrementAndGet();
                }
                return null;
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(providerCalls.get()).isEqualTo(6);
        assertThat(succeeded.get()).isEqualTo(6);
        assertThat(rejected.get()).isEqualTo(6);
    }

    @Test
    void singlePollerLeadershipPreventsDuplicatePollingAndSupportsLeaseTakeover() {
        CricketDataCoordinationStore.InMemorySharedStore sharedStore = new CricketDataCoordinationStore.InMemorySharedStore();
        MutableClock clock = new MutableClock(Instant.parse("2026-12-16T00:00:00Z"));
        CricketApiProperties props = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                true, 100, 20, 250, "shared", 30L
        );

        CricketDataProvider providerA = Mockito.mock(CricketDataProvider.class);
        when(providerA.isConfigured()).thenReturn(true);
        when(providerA.providerName()).thenReturn("cricketdata");
        when(providerA.getLiveMatches()).thenReturn(ProviderResponse.ok(List.of(summary("m1")), 1, 100, null));
        when(providerA.getRecentMatches()).thenReturn(ProviderResponse.ok(List.of(), 2, 100, null));

        CricketDataProvider providerB = Mockito.mock(CricketDataProvider.class);
        when(providerB.isConfigured()).thenReturn(true);
        when(providerB.providerName()).thenReturn("cricketdata");
        when(providerB.getLiveMatches()).thenReturn(ProviderResponse.ok(List.of(summary("m1")), 3, 100, null));
        when(providerB.getRecentMatches()).thenReturn(ProviderResponse.ok(List.of(), 4, 100, null));

        CricketDataCacheService replicaA = new CricketDataCacheService(
                providerA, props, new CricketDataQuotaTracker(sharedStore, clock, "replica-A"));
        CricketDataCacheService replicaB = new CricketDataCacheService(
                providerB, props, new CricketDataQuotaTracker(sharedStore, clock, "replica-B"));

        // At t=0: A acquires lease and polls; B sees active lease and skips
        replicaA.scheduledLiveRefresh();
        replicaB.scheduledLiveRefresh();
        verify(providerA, Mockito.times(1)).getLiveMatches();
        verify(providerB, never()).getLiveMatches();
        assertThat(sharedStore.getCurrentLeaderId()).isEqualTo("replica-A");

        // At t=+15s (< 30s lease): B still blocked
        clock.advanceSeconds(15);
        replicaB.scheduledLiveRefresh();
        verify(providerB, never()).getLiveMatches();

        // Simulate A failure (stops renewing); at t=+35s (> 30s lease expiry), B safely takes over
        clock.advanceSeconds(20);
        replicaB.scheduledLiveRefresh();
        verify(providerB, Mockito.times(1)).getLiveMatches();
        assertThat(sharedStore.getCurrentLeaderId()).isEqualTo("replica-B");
    }

    @Test
    void sharedCoordinationModeFailsClosedWhenSharedStoreMissingOrUnavailable() {
        CricketApiProperties sharedProps = new CricketApiProperties(
                "cricketdata", "https://api.cricapi.com/v1", "real-key",
                2000, 4000, 30000, 300000, 180000, 15000, 60000,
                true, 500, 50, 250, "shared", 45L
        );

        CricketDataProvider provider = Mockito.mock(CricketDataProvider.class);
        when(provider.isConfigured()).thenReturn(true);
        when(provider.providerName()).thenReturn("cricketdata");

        // 1. Missing external shared store in shared mode -> FailClosedStore
        CricketDataQuotaTracker missingStoreTracker = new CricketDataQuotaTracker(sharedProps, null);
        CricketDataCacheService failClosedService = new CricketDataCacheService(provider, sharedProps, missingStoreTracker);
        failClosedService.scheduledLiveRefresh();
        verify(provider, never()).getLiveMatches();
        assertThatThrownBy(() -> failClosedService.getMatchCentre("m1", false))
                .isInstanceOf(ProviderRateLimitException.class);

        // 2. Shared store goes unavailable after caching m1 -> stale cache served, zero outbound calls
        CricketDataCoordinationStore.InMemorySharedStore store = new CricketDataCoordinationStore.InMemorySharedStore();
        when(provider.getLiveScore("m1")).thenReturn(ProviderResponse.ok(matchCentre("m1"), 1, 500, null));
        CricketDataCacheService resilientService = new CricketDataCacheService(
                provider, sharedProps, new CricketDataQuotaTracker(store, Clock.systemUTC(), "replica-A"));
        assertThat(resilientService.getMatchCentre("m1", false).freshnessStatus()).isEqualTo(FreshnessStatus.FRESH);

        store.setForceUnavailable(true);
        resilientService.scheduledLiveRefresh();
        verify(provider, never()).getLiveMatches();
        assertThat(resilientService.getMatchCentre("m1", true).freshnessStatus()).isEqualTo(FreshnessStatus.RATE_LIMITED);
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advanceSeconds(long seconds) {
            current.updateAndGet(t -> t.plusSeconds(seconds));
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    private static NormalizedMatchSummary summary(String id) {
        return new NormalizedMatchSummary(
                id, "Team A vs Team B", MatchFormat.T20, "Test Series", "s1",
                List.of(), "MCG", Instant.now(), "Live", DiscoveryCategory.LIVE,
                List.of(), true, false, "PROVIDER_LIVE"
        );
    }

    private static NormalizedMatchCentre matchCentre(String id) {
        return new NormalizedMatchCentre(
                summary(id), 1, "Team A", "Team B", 120, 3, 72, "12.0", 20, 48,
                null, null, 10.0, null, 7, List.of(), null, List.of(), null, List.of(),
                List.of(), List.of(), false, "PROVIDER_LIVE", Instant.now(), FreshnessStatus.FRESH, null
        );
    }
}
