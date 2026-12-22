package com.crickbro.cricketdata;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Coordinates CricketData.org daily quota reservation and single-poller
 * lease leadership via {@link CricketDataCoordinationStore}.
 * Fails closed in shared/production mode if no distributed store is available.
 */
@Component
public class CricketDataQuotaTracker {

    private final CricketDataCoordinationStore store;
    private final Clock clock;
    private final String instanceId;
    private final ThreadLocal<Boolean> inReservedCall = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public CricketDataQuotaTracker() {
        this(new CricketDataCoordinationStore.InMemorySharedStore(), Clock.systemUTC(), "local-" + UUID.randomUUID());
    }

    public CricketDataQuotaTracker(Clock clock) {
        this(new CricketDataCoordinationStore.InMemorySharedStore(), clock, "local-" + UUID.randomUUID());
    }

    @Autowired
    public CricketDataQuotaTracker(
            CricketApiProperties properties,
            @Autowired(required = false) CricketDataCoordinationStore externalSharedStore
    ) {
        this(
                selectStore(properties, externalSharedStore),
                Clock.systemUTC(),
                "replica-" + UUID.randomUUID()
        );
    }

    public CricketDataQuotaTracker(CricketDataCoordinationStore store, Clock clock, String instanceId) {
        this.store = store != null ? store : new CricketDataCoordinationStore.FailClosedStore();
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.instanceId = (instanceId != null && !instanceId.isBlank()) ? instanceId : "replica-" + UUID.randomUUID();
    }

    private static CricketDataCoordinationStore selectStore(
            CricketApiProperties properties,
            CricketDataCoordinationStore externalSharedStore
    ) {
        if (externalSharedStore != null) {
            return externalSharedStore;
        }
        if (properties != null && properties.isSharedCoordinationRequired()) {
            // Production/shared profile MUST fail closed if no distributed store is wired.
            return new CricketDataCoordinationStore.FailClosedStore();
        }
        return new CricketDataCoordinationStore.InMemorySharedStore();
    }

    public boolean tryReserveOutboundCall(CricketApiProperties props, boolean backgroundPoll) {
        if (props == null || !store.isAvailable()) {
            return false;
        }
        if (backgroundPoll && (!props.pollingEnabled() || !hasValidPollingBudget(props))) {
            return false;
        }
        if (!backgroundPoll && props.dailyHardLimit() <= 0) {
            return false;
        }
        return store.tryReserveQuota(
                todayUtc(),
                props.dailyHardLimit(),
                Math.max(0, props.reserveHits()),
                backgroundPoll
        ).allowed();
    }

    public int recordRetryAttempt() {
        return store.recordRetryAttempt(todayUtc());
    }

    public int recordOutboundAttempt() {
        return store.recordRetryAttempt(todayUtc());
    }

    public int getOutboundAttemptsToday() {
        return store.getEffectiveDailyCount(todayUtc());
    }

    public void reconcileProviderQuota(Integer hitsToday, Integer hitsLimit) {
        store.reconcileProviderQuota(todayUtc(), hitsToday, hitsLimit);
    }

    public int getEffectiveDailyCount() {
        return store.getEffectiveDailyCount(todayUtc());
    }

    public Integer getLastProviderHitsToday() {
        return store.getLastProviderHitsToday(todayUtc());
    }

    public Integer getLastProviderHitsLimit() {
        return store.getLastProviderHitsLimit();
    }

    public boolean tryAcquireOrRenewPollerLease(CricketApiProperties props) {
        if (props == null || !props.pollingEnabled() || !hasValidPollingBudget(props) || !store.isAvailable()) {
            return false;
        }
        long leaseSeconds = Math.max(10L, props.pollerLeaseSeconds());
        return store.tryAcquireOrRenewPollerLease(instanceId, clock.instant(), Duration.ofSeconds(leaseSeconds));
    }

    public void releasePollerLease() {
        store.releasePollerLease(instanceId);
    }

    public boolean hasValidPollingBudget(CricketApiProperties props) {
        if (props == null || !store.isAvailable()) {
            return false;
        }
        int limit = effectiveHardLimit(props);
        int reserve = Math.max(0, props.reserveHits());
        return limit > 0 && limit > reserve;
    }

    public boolean canPollBackground(CricketApiProperties props) {
        if (props == null || !props.pollingEnabled() || !hasValidPollingBudget(props) || !store.isAvailable()) {
            return false;
        }
        int limit = effectiveHardLimit(props);
        int reserve = Math.max(0, props.reserveHits());
        return getEffectiveDailyCount() < (limit - reserve);
    }

    public boolean canExecuteOnDemand(CricketApiProperties props) {
        if (props == null || !store.isAvailable()) {
            return false;
        }
        int limit = effectiveHardLimit(props);
        return limit > 0 && getEffectiveDailyCount() < limit;
    }

    public int effectiveHardLimit(CricketApiProperties props) {
        int configured = props != null ? props.dailyHardLimit() : 0;
        if (configured <= 0) {
            return 0;
        }
        Integer providerLimit = store.getLastProviderHitsLimit();
        if (providerLimit != null && providerLimit > 0) {
            return Math.min(configured, providerLimit);
        }
        return configured;
    }

    public void beginReservedCall() {
        inReservedCall.set(Boolean.TRUE);
    }

    public void endReservedCall() {
        inReservedCall.remove();
    }

    public boolean isInReservedCall() {
        return Boolean.TRUE.equals(inReservedCall.get());
    }

    public String getInstanceId() {
        return instanceId;
    }

    private LocalDate todayUtc() {
        return LocalDate.now(clock.withZone(ZoneOffset.UTC));
    }
}
