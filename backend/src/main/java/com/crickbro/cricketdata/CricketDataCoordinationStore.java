package com.crickbro.cricketdata;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Coordination SPI for cross-replica CricketData.org daily quota accounting
 * and single-poller lease leadership.
 */
public interface CricketDataCoordinationStore {

    record ReservationResult(boolean allowed, int currentCount, Integer providerLimit) {
    }

    boolean isAvailable();

    ReservationResult tryReserveQuota(LocalDate utcDate, int hardLimit, int reserveHits, boolean backgroundPoll);

    int recordRetryAttempt(LocalDate utcDate);

    void reconcileProviderQuota(LocalDate utcDate, Integer hitsToday, Integer hitsLimit);

    int getEffectiveDailyCount(LocalDate utcDate);

    Integer getLastProviderHitsToday(LocalDate utcDate);

    Integer getLastProviderHitsLimit();

    boolean tryAcquireOrRenewPollerLease(String instanceId, Instant now, Duration leaseDuration);

    void releasePollerLease(String instanceId);

    /**
     * Fail-closed store used in shared/production mode when no distributed
     * coordination backend (e.g. Redis) is configured or reachable.
     */
    final class FailClosedStore implements CricketDataCoordinationStore {
        @Override
        public boolean isAvailable() {
            return false;
        }

        @Override
        public ReservationResult tryReserveQuota(LocalDate utcDate, int hardLimit, int reserveHits, boolean backgroundPoll) {
            return new ReservationResult(false, 0, null);
        }

        @Override
        public int recordRetryAttempt(LocalDate utcDate) {
            return 0;
        }

        @Override
        public void reconcileProviderQuota(LocalDate utcDate, Integer hitsToday, Integer hitsLimit) {
        }

        @Override
        public int getEffectiveDailyCount(LocalDate utcDate) {
            return 0;
        }

        @Override
        public Integer getLastProviderHitsToday(LocalDate utcDate) {
            return null;
        }

        @Override
        public Integer getLastProviderHitsLimit() {
            return null;
        }

        @Override
        public boolean tryAcquireOrRenewPollerLease(String instanceId, Instant now, Duration leaseDuration) {
            return false;
        }

        @Override
        public void releasePollerLease(String instanceId) {
        }
    }

    /**
     * Thread-safe in-memory store for single-node dev/test or simulated
     * multi-replica coordination tests.
     */
    final class InMemorySharedStore implements CricketDataCoordinationStore {
        private LocalDate activeDate = LocalDate.MIN;
        private int outboundCount = 0;
        private Integer providerHitsToday = null;
        private Integer providerHitsLimit = null;
        private String leaderInstanceId = null;
        private Instant leaseExpiresAt = Instant.EPOCH;
        private final AtomicInteger simulatedErrors = new AtomicInteger(0);
        private final AtomicReference<Boolean> forceUnavailable = new AtomicReference<>(Boolean.FALSE);

        public void setForceUnavailable(boolean unavailable) {
            this.forceUnavailable.set(unavailable);
        }

        @Override
        public boolean isAvailable() {
            return !Boolean.TRUE.equals(forceUnavailable.get());
        }

        @Override
        public synchronized ReservationResult tryReserveQuota(
                LocalDate utcDate,
                int hardLimit,
                int reserveHits,
                boolean backgroundPoll
        ) {
            if (!isAvailable()) {
                return new ReservationResult(false, 0, providerHitsLimit);
            }
            rolloverIfNeeded(utcDate);
            int effectiveLimit = providerHitsLimit != null && providerHitsLimit > 0
                    ? Math.min(hardLimit, providerHitsLimit)
                    : hardLimit;
            if (effectiveLimit <= 0) {
                return new ReservationResult(false, currentEffectiveLocked(), providerHitsLimit);
            }
            int ceiling = backgroundPoll
                    ? effectiveLimit - Math.max(0, reserveHits)
                    : effectiveLimit;
            int current = currentEffectiveLocked();
            if (ceiling <= 0 || current >= ceiling) {
                return new ReservationResult(false, current, providerHitsLimit);
            }
            outboundCount++;
            return new ReservationResult(true, currentEffectiveLocked(), providerHitsLimit);
        }

        @Override
        public synchronized int recordRetryAttempt(LocalDate utcDate) {
            if (!isAvailable()) {
                return 0;
            }
            rolloverIfNeeded(utcDate);
            outboundCount++;
            return currentEffectiveLocked();
        }

        @Override
        public synchronized void reconcileProviderQuota(LocalDate utcDate, Integer hitsToday, Integer hitsLimit) {
            if (!isAvailable()) {
                return;
            }
            rolloverIfNeeded(utcDate);
            if (hitsToday != null && hitsToday >= 0) {
                this.providerHitsToday = this.providerHitsToday == null
                        ? hitsToday
                        : Math.max(this.providerHitsToday, hitsToday);
            }
            if (hitsLimit != null && hitsLimit > 0) {
                this.providerHitsLimit = hitsLimit;
            }
        }

        @Override
        public synchronized int getEffectiveDailyCount(LocalDate utcDate) {
            rolloverIfNeeded(utcDate);
            return currentEffectiveLocked();
        }

        @Override
        public synchronized Integer getLastProviderHitsToday(LocalDate utcDate) {
            rolloverIfNeeded(utcDate);
            return providerHitsToday;
        }

        @Override
        public synchronized Integer getLastProviderHitsLimit() {
            return providerHitsLimit;
        }

        @Override
        public synchronized boolean tryAcquireOrRenewPollerLease(String instanceId, Instant now, Duration leaseDuration) {
            if (!isAvailable() || instanceId == null || instanceId.isBlank()) {
                return false;
            }
            if (leaderInstanceId == null
                    || leaderInstanceId.equals(instanceId)
                    || !now.isBefore(leaseExpiresAt)) {
                leaderInstanceId = instanceId;
                leaseExpiresAt = now.plus(leaseDuration);
                return true;
            }
            return false;
        }

        @Override
        public synchronized void releasePollerLease(String instanceId) {
            if (leaderInstanceId != null && leaderInstanceId.equals(instanceId)) {
                leaderInstanceId = null;
                leaseExpiresAt = Instant.EPOCH;
            }
        }

        public synchronized String getCurrentLeaderId() {
            return leaderInstanceId;
        }

        private void rolloverIfNeeded(LocalDate utcDate) {
            if (!utcDate.equals(activeDate)) {
                activeDate = utcDate;
                outboundCount = 0;
                providerHitsToday = null;
            }
        }

        private int currentEffectiveLocked() {
            return providerHitsToday != null ? Math.max(outboundCount, providerHitsToday) : outboundCount;
        }
    }
}
