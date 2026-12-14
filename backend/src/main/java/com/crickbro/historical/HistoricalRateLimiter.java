package com.crickbro.historical;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Instance-local sliding-window rate limiter with separated, bounded bucket stores
 * for ingestion, historical browsing, and AI companion chat.
 *
 * <p><strong>Bounded Capacity &amp; Overflow:</strong> Each store tracks up to {@code maxKeys}
 * distinct identities. Once capacity is reached, existing active buckets are never evicted;
 * additional new identities share a single bounded overflow bucket so identity churn cannot
 * reset an active user's quota.
 *
 * <p><strong>Limitations:</strong> Rate-limit counters are stored in local JVM memory and are not
 * shared across horizontal replicas or persisted across restarts. In multi-instance deployments,
 * enforce distributed rate limits at the API gateway / Redis layer as well.
 */
@Component
public class HistoricalRateLimiter {

    private static final int MAX_IMPORT_KEYS = 2048;
    private static final int MAX_BROWSE_KEYS = 4096;
    private static final int MAX_AI_CHAT_KEYS = 4096;

    private final int importMaxRequests;
    private final int browseMaxRequests;
    private final int aiChatMaxRequests;
    private final Duration windowDuration;
    private final RateBucketStore importStore;
    private final RateBucketStore browseStore;
    private final RateBucketStore aiChatStore;

    public HistoricalRateLimiter(
            int importMaxRequests,
            int browseMaxRequests,
            long windowSeconds
    ) {
        this(importMaxRequests, browseMaxRequests, 30, windowSeconds);
    }

    @Autowired
    public HistoricalRateLimiter(
            @Value("${crickbro.historical.rate-limit.import-max-requests:20}") int importMaxRequests,
            @Value("${crickbro.historical.rate-limit.browse-max-requests:120}") int browseMaxRequests,
            @Value("${crickbro.historical.rate-limit.ai-chat-max-requests:30}") int aiChatMaxRequests,
            @Value("${crickbro.historical.rate-limit.window-seconds:60}") long windowSeconds
    ) {
        this.importMaxRequests = Math.max(1, importMaxRequests);
        this.browseMaxRequests = Math.max(1, browseMaxRequests);
        this.aiChatMaxRequests = Math.max(1, aiChatMaxRequests);
        this.windowDuration = Duration.ofSeconds(Math.max(1L, windowSeconds));
        this.importStore = new RateBucketStore(MAX_IMPORT_KEYS, this.importMaxRequests, this.windowDuration);
        this.browseStore = new RateBucketStore(MAX_BROWSE_KEYS, this.browseMaxRequests, this.windowDuration);
        this.aiChatStore = new RateBucketStore(MAX_AI_CHAT_KEYS, this.aiChatMaxRequests, this.windowDuration);
    }

    public void checkImportAllowed(UUID operatorId, String clientIp) {
        String key = operatorId != null
                ? "import:user:" + operatorId
                : "import:ip:" + normalizeIp(clientIp);
        importStore.checkAndRecord(
                key,
                "Historical import rate limit exceeded (" + importMaxRequests + " requests per " + windowDuration.toSeconds() + "s)"
        );
    }

    public void checkBrowseAllowed(String clientIp) {
        checkBrowseAllowed(null, clientIp);
    }

    public void checkBrowseAllowed(UUID authenticatedUserId, String clientIp) {
        String key = authenticatedUserId != null
                ? "browse:user:" + authenticatedUserId
                : "browse:ip:" + normalizeIp(clientIp);
        browseStore.checkAndRecord(
                key,
                "Historical browse rate limit exceeded (" + browseMaxRequests + " requests per " + windowDuration.toSeconds() + "s)"
        );
    }

    public void checkAiChatAllowed(UUID authenticatedUserId, String clientIp) {
        String key = authenticatedUserId != null
                ? "ai-chat:user:" + authenticatedUserId
                : "ai-chat:ip:" + normalizeIp(clientIp);
        aiChatStore.checkAndRecord(
                key,
                "AI chat rate limit exceeded (" + aiChatMaxRequests + " requests per " + windowDuration.toSeconds() + "s)"
        );
    }

    private static String normalizeIp(String clientIp) {
        return (clientIp != null && !clientIp.isBlank()) ? clientIp.trim() : "unknown";
    }

    private static final class RateBucketStore {
        private final int maxKeys;
        private final int maxRequests;
        private final Duration windowDuration;
        private final Map<String, ArrayDeque<Instant>> buckets;
        private final ArrayDeque<Instant> overflowBucket;

        private RateBucketStore(int maxKeys, int maxRequests, Duration windowDuration) {
            this.maxKeys = maxKeys;
            this.maxRequests = maxRequests;
            this.windowDuration = windowDuration;
            this.buckets = new HashMap<>(256);
            this.overflowBucket = new ArrayDeque<>();
        }

        private synchronized void checkAndRecord(String key, String message) {
            Instant now = Instant.now();
            Instant cutoff = now.minus(windowDuration);
            ArrayDeque<Instant> timestamps = buckets.get(key);
            if (timestamps == null) {
                if (buckets.size() < maxKeys) {
                    timestamps = new ArrayDeque<>();
                    buckets.put(key, timestamps);
                } else {
                    timestamps = overflowBucket;
                }
            }
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                Instant oldest = timestamps.peekFirst();
                long retryAfter = oldest != null
                        ? Math.max(1L, Duration.between(now, oldest.plus(windowDuration)).toSeconds() + 1L)
                        : windowDuration.toSeconds();
                throw new RateLimitExceededException(message, retryAfter);
            }
            timestamps.addLast(now);
        }
    }
}
