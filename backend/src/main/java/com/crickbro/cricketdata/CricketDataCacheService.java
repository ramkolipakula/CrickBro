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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Single backend integration point with caching, scheduled refresh,
 * backoff on failure, and stale-cache preservation.
 */
@Service
public class CricketDataCacheService {

    private static final Logger log = LoggerFactory.getLogger(CricketDataCacheService.class);

    private final CricketDataProvider provider;
    private final CricketApiProperties properties;

    private final AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> liveBucket =
            new AtomicReference<>(CachedBucket.empty());
    private final AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> upcomingBucket =
            new AtomicReference<>(CachedBucket.empty());
    private final AtomicReference<CachedBucket<List<NormalizedMatchSummary>>> recentBucket =
            new AtomicReference<>(CachedBucket.empty());
    private final Map<String, CachedBucket<NormalizedMatchCentre>> matchCentreCache = new ConcurrentHashMap<>();

    private volatile Instant backoffUntil = Instant.EPOCH;
    private volatile int consecutiveFailures = 0;
    private volatile Integer lastHitsToday = null;
    private volatile Integer lastHitsLimit = null;

    public CricketDataCacheService(CricketDataProvider provider, CricketApiProperties properties) {
        this.provider = provider;
        this.properties = properties;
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
            refreshLiveAndRecent();
        }
        if (forceRefresh || needsRefresh(upcomingBucket.get(), properties.upcomingRefreshMs())) {
            refreshUpcoming();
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
                lastHitsToday,
                lastHitsLimit,
                live.data() != null ? live.data() : List.of(),
                upcoming.data() != null ? upcoming.data() : List.of(),
                recent.data() != null ? recent.data() : List.of()
        );
    }

    public NormalizedMatchCentre getMatchCentre(String matchId, boolean forceRefresh) {
        if (!provider.isConfigured()) {
            throw new ProviderException("CRICKET_API_KEY is not configured on the backend server", 503);
        }

        CachedBucket<NormalizedMatchCentre> existing = matchCentreCache.get(matchId);
        long ttlMs = existing != null && existing.data() != null && existing.data().summary().matchEnded()
                ? properties.recentRefreshMs()
                : properties.matchCentreTtlMs();

        if (!forceRefresh && existing != null && existing.data() != null && !isStale(existing.lastUpdatedAt(), ttlMs)) {
            return existing.data();
        }

        if (isInBackoff() && existing != null && existing.data() != null) {
            return withFreshness(existing.data(), existing.freshness(), existing.notice());
        }

        try {
            ProviderResponse<NormalizedMatchCentre> resp = provider.getLiveScore(matchId);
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
            matchCentreCache.put(matchId, new CachedBucket<>(fresh, now, FreshnessStatus.FRESH, resp.notice()));
            return fresh;
        } catch (ProviderRateLimitException ex) {
            triggerBackoff();
            if (existing != null && existing.data() != null) {
                NormalizedMatchCentre stale = withFreshness(
                        existing.data(), FreshnessStatus.RATE_LIMITED,
                        "Provider rate limit reached; serving cached data from " + existing.lastUpdatedAt());
                matchCentreCache.put(matchId, new CachedBucket<>(stale, existing.lastUpdatedAt(), FreshnessStatus.RATE_LIMITED, stale.providerNotice()));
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
                matchCentreCache.put(matchId, new CachedBucket<>(stale, existing.lastUpdatedAt(), FreshnessStatus.STALE_CACHE, stale.providerNotice()));
                return stale;
            }
            throw new ProviderException(safeMessage, ex.getStatusCode());
        }
    }

    public List<NormalizedBallEntry> getBallByBall(String matchId) {
        if (!provider.isConfigured()) {
            throw new ProviderException("CRICKET_API_KEY is not configured on the backend server", 503);
        }
        CachedBucket<NormalizedMatchCentre> cached = matchCentreCache.get(matchId);
        if (isInBackoff() && cached != null && cached.data() != null) {
            return cached.data().recentDeliveries();
        }
        try {
            ProviderResponse<List<NormalizedBallEntry>> resp = provider.getBallByBall(matchId);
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
        if (!provider.isConfigured() || isInBackoff()) {
            return;
        }
        refreshLiveAndRecent();
    }

    @Scheduled(fixedDelayString = "${crickbro.cricket-api.upcoming-refresh-ms:300000}")
    public void scheduledUpcomingRefresh() {
        if (!provider.isConfigured() || isInBackoff()) {
            return;
        }
        refreshUpcoming();
    }

    public synchronized void refreshLiveAndRecent() {
        if (!provider.isConfigured()) {
            return;
        }
        if (isInBackoff() && liveBucket.get().data() != null) {
            return;
        }
        try {
            ProviderResponse<List<NormalizedMatchSummary>> liveResp = provider.getLiveMatches();
            ProviderResponse<List<NormalizedMatchSummary>> recentResp = provider.getRecentMatches();
            recordQuota(liveResp.hitsToday(), liveResp.hitsLimit());
            clearBackoff();
            Instant now = Instant.now();
            liveBucket.set(new CachedBucket<>(liveResp.data(), now, FreshnessStatus.FRESH, liveResp.notice()));
            recentBucket.set(new CachedBucket<>(recentResp.data(), now, FreshnessStatus.FRESH, recentResp.notice()));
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
        if (!provider.isConfigured()) {
            return;
        }
        if (isInBackoff() && upcomingBucket.get().data() != null) {
            return;
        }
        try {
            ProviderResponse<List<NormalizedMatchSummary>> upcomingResp = provider.getUpcomingMatches();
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
        if (hitsToday != null) this.lastHitsToday = hitsToday;
        if (hitsLimit != null) this.lastHitsLimit = hitsLimit;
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
