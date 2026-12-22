package com.crickbro.cricketdata;

import com.crickbro.cricketdata.CricketDataProvider.ProviderResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.FreshnessStatus;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedBallEntry;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.crickbro.service.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Single backend integration point with bounded LRU caching, lease-coordinated
 * scheduled refresh, atomic daily quota reservation, backoff on failure, and
 * stale-cache preservation.
 */
@Service
public class CricketDataCacheService {

    private static final Logger log = LoggerFactory.getLogger(CricketDataCacheService.class);
    private static final int DEFAULT_MATCH_CACHE_MAX_SIZE = 250;

    private final CricketDataProvider provider;
    private final CricketApiProperties properties;
    private final CricketDataQuotaTracker quotaTracker;
    private final int matchCentreCacheMaxSize;

    private final AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> liveBucket =
            new AtomicReference<>(CachedBucket.empty());
    private final AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> upcomingBucket =
            new AtomicReference<>(CachedBucket.empty());
    private final AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> recentBucket =
            new AtomicReference<>(CachedBucket.empty());
    private final Map<String, CachedBucket<NormalizedMatchCentre>> matchCentreCache;
    private final Object matchCacheLock = new Object();

    private volatile Instant backoffUntil = Instant.EPOCH;
    private volatile int consecutiveFailures = 0;

    public CricketDataCacheService(CricketDataProvider provider, CricketApiProperties properties) {
        this(provider, properties, new CricketDataQuotaTracker());
    }

    @Autowired
    public CricketDataCacheService(
            CricketDataProvider provider,
            CricketApiProperties properties,
            @Autowired(required = false) CricketDataQuotaTracker quotaTracker
    ) {
        this.provider = provider;
        this.properties = properties;
        this.quotaTracker = quotaTracker != null ? quotaTracker : new CricketDataQuotaTracker();
        int configuredMax = properties != null ? properties.matchCentreCacheMaxSize() : 0;
        this.matchCentreCacheMaxSize = configuredMax > 0 ? configuredMax : DEFAULT_MATCH_CACHE_MAX_SIZE;
        this.matchCentreCache = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CachedBucket<NormalizedMatchCentre>> eldest) {
                return size() > CricketDataCacheService.this.matchCentreCacheMaxSize;
            }
        };
    }

    public LiveDashboardResponse getDashboard(boolean forceRefresh) {
        if (!provider.isConfigured()) {
            return new LiveDashboardResponse(
                    false,
                    provider.providerName(),
                    FreshnessStatus.UNCONFIGURED,
                    null,
                    "CRICKET_API_KEY is not configured on the backend server. Configure CRICKET_API_KEY in backend environment variables to load live, upcoming, and recent matches.",
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of()
            );
        }

        if (forceRefresh || needsRefresh(liveBucket.get(), properties.liveRefreshMs())) {
            refreshLiveAndRecent(false);
        }
        if (forceRefresh || needsRefresh(upcomingBucket.get(), properties.upcomingRefreshMs())) {
            refreshUpcoming(false);
        }

        CachedBucket<List<NormalizedMatchSummary>> live = liveBucket.get();
        CachedBucket<List<NormalizedMatchSummary>> upcoming = upcomingBucket.get();
        CachedBucket<List<NormalizedMatchSummary>> recent = recentBucket.get();

        FreshnessStatus overallFreshness = live.freshness();
        Instant latestTimestamp = maxInstant(live.lastUpdatedAt(), maxInstant(upcoming.lastUpdatedAt(), recent.lastUpdatedAt()));
        String notice = live.notice() != null ? live.notice() : upcoming.notice();

        return new LiveDashboardResponse(
                true,
                provider.providerName(),
                overallFreshness,
                latestTimestamp,
                notice,
                quotaTracker.getLastProviderHitsToday() != null
                        ? quotaTracker.getLastProviderHitsToday()
                        : quotaTracker.getOutboundAttemptsToday(),
                quotaTracker.effectiveHardLimit(properties) > 0
                        ? quotaTracker.effectiveHardLimit(properties)
                        : quotaTracker.getLastProviderHitsLimit(),
                live.data() != null ? live.data() : List.of(),
                upcoming.data() != null ? upcoming.data() : List.of(),
                recent.data() != null ? recent.data() : List.of()
        );
    }

    public NormalizedMatchCentre getMatchCentre(String matchId, boolean forceRefresh) {
        if (!provider.isConfigured()) {
            throw new ProviderException("CRICKET_API_KEY is not configured on the backend server", 503);
        }

        CachedBucket<NormalizedMatchCentre> existing = getCachedMatchCentre(matchId);
        long ttlMs = existing != null && existing.data() != null && existing.data().summary().matchEnded()
                ? properties.recentRefreshMs()
                : properties.matchCentreTtlMs();

        if (!forceRefresh && existing != null && existing.data() != null && !isStale(existing.lastUpdatedAt(), ttlMs)) {
            return existing.data();
        }

        if (isInBackoff() && existing != null && existing.data() != null) {
            return withFreshness(existing.data(), existing.freshness(), existing.notice());
        }

        if (!quotaTracker.tryReserveOutboundCall(properties, false)) {
            if (existing != null && existing.data() != null) {
                NormalizedMatchCentre stale = withFreshness(
                        existing.data(),
                        FreshnessStatus.RATE_LIMITED,
                        "CricketData daily quota budget exhausted; serving cached data from " + existing.lastUpdatedAt()
                );
                putCachedMatchCentre(matchId, new CachedBucket<>(stale, existing.lastUpdatedAt(), FreshnessStatus.RATE_LIMITED, stale.providerNotice()));
                return stale;
            }
            throw new ProviderRateLimitException("CricketData daily quota budget exhausted or coordination store unavailable");
        }

        try {
            ProviderResponse<NormalizedMatchCentre> resp = executeReservedProviderCall(() -> provider.getLiveScore(matchId));
            recordQuota(resp.hitsToday(), resp.hitsLimit());
            clearBackoff();
            Instant now = Instant.now();
            NormalizedMatchCentre fresh = new NormalizedMatchCentre(
                    resp.data().summary(),
                    resp.data().currentInningsNumber(),
                    resp.data().battingTeam(),
                    resp.data().bowlingTeam(),
                    resp.data().runs(),
                    resp.data().wickets(),
                    resp.data().legalBalls(),
                    resp.data().overs(),
                    resp.data().maxOvers(),
                    resp.data().ballsRemaining(),
                    resp.data().target(),
                    resp.data().runsRequired(),
                    resp.data().currentRunRate(),
                    resp.data().requiredRunRate(),
                    resp.data().wicketsRemaining(),
                    resp.data().currentBatters(),
                    resp.data().currentBowler(),
                    resp.data().innings(),
                    resp.data().bowlingQuota(),
                    resp.data().recentDeliveries(),
                    resp.data().playingXiTeamA(),
                    resp.data().playingXiTeamB(),
                    resp.data().ballByBallAvailable(),
                    resp.data().dataSource(),
                    now,
                    FreshnessStatus.FRESH,
                    resp.notice()
            );
            putCachedMatchCentre(matchId, new CachedBucket<>(fresh, now, FreshnessStatus.FRESH, resp.notice()));
            return fresh;
        } catch (ProviderRateLimitException ex) {
            triggerBackoff();
            if (existing != null && existing.data() != null) {
                NormalizedMatchCentre stale = withFreshness(
                        existing.data(), FreshnessStatus.RATE_LIMITED,
                        "Provider rate limit reached; serving cached data from " + existing.lastUpdatedAt());
                putCachedMatchCentre(matchId, new CachedBucket<>(stale, existing.lastUpdatedAt(), FreshnessStatus.RATE_LIMITED, stale.providerNotice()));
                return stale;
            }
            throw ex;
        } catch (ProviderException ex) {
            String safeMessage = sanitizeProviderMessage(ex.getMessage());
            if (ex.getStatusCode() == 404) {
                throw new ResourceNotFoundException(safeMessage);
            }
            triggerBackoff();
            if (existing != null && existing.data() != null) {
                NormalizedMatchCentre stale = withFreshness(
                        existing.data(), FreshnessStatus.STALE_CACHE,
                        "Temporary provider error; serving cached data (" + safeMessage + ")");
                putCachedMatchCentre(matchId, new CachedBucket<>(stale, existing.lastUpdatedAt(), FreshnessStatus.STALE_CACHE, stale.providerNotice()));
                return stale;
            }
            throw new ProviderException(safeMessage, ex.getStatusCode());
        }
    }

    public List<NormalizedBallEntry> getBallByBall(String matchId) {
        if (!provider.isConfigured()) {
            throw new ProviderException("CRICKET_API_KEY is not configured on the backend server", 503);
        }
        CachedBucket<NormalizedMatchCentre> cached = getCachedMatchCentre(matchId);
        if (isInBackoff() && cached != null && cached.data() != null) {
            return cached.data().recentDeliveries();
        }
        if (!quotaTracker.tryReserveOutboundCall(properties, false)) {
            if (cached != null && cached.data() != null) {
                return cached.data().recentDeliveries();
            }
            throw new ProviderRateLimitException("CricketData daily quota budget exhausted or coordination store unavailable");
        }
        try {
            ProviderResponse<List<NormalizedBallEntry>> resp = executeReservedProviderCall(() -> provider.getBallByBall(matchId));
            recordQuota(resp.hitsToday(), resp.hitsLimit());
            return resp.data();
        } catch (ProviderException ex) {
            if (cached != null && cached.data() != null) {
                return cached.data().recentDeliveries();
            }
            throw new ProviderException(sanitizeProviderMessage(ex.getMessage()), ex.getStatusCode());
        }
    }

    @Scheduled(fixedDelayString = "${crickbro.cricket-api.live-refresh-ms:30000}")
    public void scheduledLiveRefresh() {
        if (!provider.isConfigured() || isInBackoff() || !quotaTracker.canPollBackground(properties)) {
            return;
        }
        if (!quotaTracker.tryAcquireOrRenewPollerLease(properties)) {
            return;
        }
        refreshLiveAndRecent(true);
    }

    @Scheduled(fixedDelayString = "${crickbro.cricket-api.upcoming-refresh-ms:300000}")
    public void scheduledUpcomingRefresh() {
        if (!provider.isConfigured() || isInBackoff() || !quotaTracker.canPollBackground(properties)) {
            return;
        }
        if (!quotaTracker.tryAcquireOrRenewPollerLease(properties)) {
            return;
        }
        refreshUpcoming(true);
    }

    public synchronized void refreshLiveAndRecent() {
        refreshLiveAndRecent(false);
    }

    public synchronized void refreshLiveAndRecent(boolean backgroundPoll) {
        if (!provider.isConfigured()) {
            return;
        }
        if (isInBackoff() && liveBucket.get().data() != null) {
            return;
        }
        if (!quotaTracker.tryReserveOutboundCall(properties, backgroundPoll)) {
            markQuotaExhaustedOnBucket(liveBucket);
            markQuotaExhaustedOnBucket(recentBucket);
            return;
        }
        try {
            ProviderResponse<List<NormalizedMatchSummary>> liveResp = executeReservedProviderCall(provider::getLiveMatches);
            recordQuota(liveResp.hitsToday(), liveResp.hitsLimit());
            Instant now = Instant.now();
            liveBucket.set(new CachedBucket<>(liveResp.data(), now, FreshnessStatus.FRESH, liveResp.notice()));

            if (!quotaTracker.tryReserveOutboundCall(properties, backgroundPoll)) {
                markQuotaExhaustedOnBucket(recentBucket);
                return;
            }
            ProviderResponse<List<NormalizedMatchSummary>> recentResp = executeReservedProviderCall(provider::getRecentMatches);
            recordQuota(recentResp.hitsToday(), recentResp.hitsLimit());
            clearBackoff();
            recentBucket.set(new CachedBucket<>(recentResp.data(), Instant.now(), FreshnessStatus.FRESH, recentResp.notice()));
        } catch (ProviderRateLimitException ex) {
            triggerBackoff();
            String safeMessage = sanitizeProviderMessage(ex.getMessage());
            preserveOnError(liveBucket, FreshnessStatus.RATE_LIMITED, safeMessage);
            preserveOnError(recentBucket, FreshnessStatus.RATE_LIMITED, safeMessage);
            log.warn("Rate limit on live refresh: {}", safeMessage);
        } catch (ProviderException ex) {
            triggerBackoff();
            String safeMessage = sanitizeProviderMessage(ex.getMessage());
            preserveOnError(liveBucket, FreshnessStatus.STALE_CACHE, safeMessage);
            preserveOnError(recentBucket, FreshnessStatus.STALE_CACHE, safeMessage);
            log.warn("Provider error on live refresh (preserving cache): {}", safeMessage);
        }
    }

    public synchronized void refreshUpcoming() {
        refreshUpcoming(false);
    }

    public synchronized void refreshUpcoming(boolean backgroundPoll) {
        if (!provider.isConfigured()) {
            return;
        }
        if (isInBackoff() && upcomingBucket.get().data() != null) {
            return;
        }
        if (!quotaTracker.tryReserveOutboundCall(properties, backgroundPoll)) {
            markQuotaExhaustedOnBucket(upcomingBucket);
            return;
        }
        try {
            ProviderResponse<List<NormalizedMatchSummary>> upcomingResp = executeReservedProviderCall(provider::getUpcomingMatches);
            recordQuota(upcomingResp.hitsToday(), upcomingResp.hitsLimit());
            clearBackoff();
            Instant now = Instant.now();
            upcomingBucket.set(new CachedBucket<>(upcomingResp.data(), now, FreshnessStatus.FRESH, upcomingResp.notice()));
        } catch (ProviderRateLimitException ex) {
            triggerBackoff();
            preserveOnError(upcomingBucket, FreshnessStatus.RATE_LIMITED, sanitizeProviderMessage(ex.getMessage()));
        } catch (ProviderException ex) {
            triggerBackoff();
            preserveOnError(upcomingBucket, FreshnessStatus.STALE_CACHE, sanitizeProviderMessage(ex.getMessage()));
        }
    }

    public int getMatchCentreCacheSize() {
        synchronized (matchCacheLock) {
            return matchCentreCache.size();
        }
    }

    public CricketDataQuotaTracker getQuotaTracker() {
        return quotaTracker;
    }

    private CachedBucket<NormalizedMatchCentre> getCachedMatchCentre(String matchId) {
        synchronized (matchCacheLock) {
            return matchCentreCache.get(matchId);
        }
    }

    private void putCachedMatchCentre(String matchId, CachedBucket<NormalizedMatchCentre> bucket) {
        synchronized (matchCacheLock) {
            matchCentreCache.put(matchId, bucket);
        }
    }

    private <T> T executeReservedProviderCall(Supplier<T> call) {
        quotaTracker.beginReservedCall();
        try {
            return call.get();
        } finally {
            quotaTracker.endReservedCall();
        }
    }

    private void markQuotaExhaustedOnBucket(AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> bucketRef) {
        String msg = quotaTracker.effectiveHardLimit(properties) <= 0
                ? "CricketData daily quota budget is unconfigured or coordination store unavailable"
                : "CricketData daily quota budget exhausted; serving cached data";
        preserveOnError(bucketRef, FreshnessStatus.RATE_LIMITED, msg);
    }

    private String sanitizeProviderMessage(String message) {
        return CricketDataOrgProvider.redactApiKey(message, properties.apiKey());
    }

    private <T> void preserveOnError(
            AtomicReference<CachedBucket<List<T>>> bucketRef,
            FreshnessStatus errorStatus,
            String reason
    ) {
        CachedBucket<List<T>> current = bucketRef.get();
        if (current.data() != null && !current.data().isEmpty()) {
            bucketRef.set(new CachedBucket<>(current.data(), current.lastUpdatedAt(), errorStatus, reason));
        } else {
            FreshnessStatus effective = errorStatus == FreshnessStatus.RATE_LIMITED
                    ? FreshnessStatus.RATE_LIMITED
                    : FreshnessStatus.PROVIDER_ERROR;
            bucketRef.set(new CachedBucket<>(current.data() != null ? current.data() : List.of(),
                    current.lastUpdatedAt(), effective, reason));
        }
    }

    private boolean needsRefresh(CachedBucket<?> bucket, long ttlMs) {
        if (bucket.data() == null || bucket.lastUpdatedAt() == null) {
            return true;
        }
        return isStale(bucket.lastUpdatedAt(), ttlMs);
    }

    private boolean isStale(Instant lastUpdated, long ttlMs) {
        if (lastUpdated == null) {
            return true;
        }
        return Instant.now().isAfter(lastUpdated.plusMillis(Math.max(1000L, ttlMs)));
    }

    private boolean isInBackoff() {
        return Instant.now().isBefore(backoffUntil);
    }

    private void triggerBackoff() {
        consecutiveFailures = Math.min(5, consecutiveFailures + 1);
        long baseBackoff = Math.max(5000L, properties.failureBackoffMs());
        long delay = baseBackoff * (1L << (consecutiveFailures - 1));
        backoffUntil = Instant.now().plusMillis(Math.min(delay, 600_000L));
    }

    private void clearBackoff() {
        consecutiveFailures = 0;
        backoffUntil = Instant.EPOCH;
    }

    private void recordQuota(Integer hitsToday, Integer hitsLimit) {
        quotaTracker.reconcileProviderQuota(hitsToday, hitsLimit);
    }

    private static Instant maxInstant(Instant a, Instant b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }

    private static NormalizedMatchCentre withFreshness(
            NormalizedMatchCentre c, FreshnessStatus status, String notice) {
        return new NormalizedMatchCentre(
                c.summary(), c.currentInningsNumber(), c.battingTeam(), c.bowlingTeam(),
                c.runs(), c.wickets(), c.legalBalls(), c.overs(), c.maxOvers(), c.ballsRemaining(),
                c.target(), c.runsRequired(), c.currentRunRate(), c.requiredRunRate(),
                c.wicketsRemaining(), c.currentBatters(), c.currentBowler(), c.innings(),
                c.bowlingQuota(), c.recentDeliveries(), c.playingXiTeamA(), c.playingXiTeamB(),
                c.ballByBallAvailable(), c.dataSource(), c.lastUpdatedAt(), status, notice);
    }

    private record CachedBucket<T>(T data, Instant lastUpdatedAt, FreshnessStatus freshness, String notice) {
        static <T> CachedBucket<T> empty() {
            return new CachedBucket<>(null, null, FreshnessStatus.FRESH, null);
        }
    }
}
