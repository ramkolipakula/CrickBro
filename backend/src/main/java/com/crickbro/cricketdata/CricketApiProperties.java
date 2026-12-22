package com.crickbro.cricketdata;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "crickbro.cricket-api")
public record CricketApiProperties(
        String provider,
        String baseUrl,
        String apiKey,
        int connectTimeoutMs,
        int readTimeoutMs,
        long liveRefreshMs,
        long upcomingRefreshMs,
        long recentRefreshMs,
        long matchCentreTtlMs,
        long failureBackoffMs,
        boolean pollingEnabled,
        int dailyHardLimit,
        int reserveHits,
        int matchCentreCacheMaxSize,
        String coordinationMode,
        long pollerLeaseSeconds
) {
    @ConstructorBinding
    public CricketApiProperties {
    }

    /**
     * Backwards-compatible 10-arg constructor for unit tests.
     */
    public CricketApiProperties(
            String provider,
            String baseUrl,
            String apiKey,
            int connectTimeoutMs,
            int readTimeoutMs,
            long liveRefreshMs,
            long upcomingRefreshMs,
            long recentRefreshMs,
            long matchCentreTtlMs,
            long failureBackoffMs
    ) {
        this(
                provider, baseUrl, apiKey,
                connectTimeoutMs, readTimeoutMs, liveRefreshMs, upcomingRefreshMs,
                recentRefreshMs, matchCentreTtlMs, failureBackoffMs,
                true, 100, 20, 250, "local", 45L
        );
    }

    /**
     * Backwards-compatible 14-arg constructor for unit tests.
     */
    public CricketApiProperties(
            String provider,
            String baseUrl,
            String apiKey,
            int connectTimeoutMs,
            int readTimeoutMs,
            long liveRefreshMs,
            long upcomingRefreshMs,
            long recentRefreshMs,
            long matchCentreTtlMs,
            long failureBackoffMs,
            boolean pollingEnabled,
            int dailyHardLimit,
            int reserveHits,
            int matchCentreCacheMaxSize
    ) {
        this(
                provider, baseUrl, apiKey,
                connectTimeoutMs, readTimeoutMs, liveRefreshMs, upcomingRefreshMs,
                recentRefreshMs, matchCentreTtlMs, failureBackoffMs,
                pollingEnabled, dailyHardLimit, reserveHits, matchCentreCacheMaxSize,
                "local", 45L
        );
    }

    public boolean hasValidApiKey() {
        return apiKey != null
                && !apiKey.isBlank()
                && !apiKey.equalsIgnoreCase("your_key")
                && !apiKey.equalsIgnoreCase("your_cricketdata_api_key");
    }

    public boolean isSharedCoordinationRequired() {
        return coordinationMode != null && "shared".equalsIgnoreCase(coordinationMode.trim());
    }
}
