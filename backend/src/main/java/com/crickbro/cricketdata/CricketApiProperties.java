package com.crickbro.cricketdata;

import org.springframework.boot.context.properties.ConfigurationProperties;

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
        long failureBackoffMs
) {
    public boolean hasValidApiKey() {
        return apiKey != null
                && !apiKey.isBlank()
                && !apiKey.equalsIgnoreCase("your_key")
                && !apiKey.equalsIgnoreCase("your_cricketdata_api_key");
    }
}
