package com.crickbro.streaming;

import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.NormalizedMatchModels.FreshnessStatus;
import com.crickbro.cricketdata.NormalizedMatchModels.LiveDashboardResponse;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StreamingMatchmakingServiceTest {

    private static LiveDashboardResponse emptyDashboard() {
        return new LiveDashboardResponse(
                false,
                "cricketdata",
                FreshnessStatus.UNCONFIGURED,
                Instant.now(),
                "unconfigured",
                0,
                0,
                List.of(),
                List.of(),
                List.of()
        );
    }

    @Test
    void demoDisabledReturnsNoHardcodedHighlights() {
        CricketDataCacheService cache = mock(CricketDataCacheService.class);
        when(cache.getDashboard(false)).thenReturn(emptyDashboard());
        FanConnectReportRepository repo = mock(FanConnectReportRepository.class);

        StreamingMatchmakingService service = new StreamingMatchmakingService(cache, repo, false);
        var hub = service.getStreamingHub();

        assertThat(hub.highlights()).isEmpty();
        assertThat(hub.liveStreams()).isEmpty();
    }

    @Test
    void demoEnabledReturnsLabeledSampleHighlights() {
        CricketDataCacheService cache = mock(CricketDataCacheService.class);
        when(cache.getDashboard(false)).thenReturn(emptyDashboard());
        FanConnectReportRepository repo = mock(FanConnectReportRepository.class);

        StreamingMatchmakingService service = new StreamingMatchmakingService(cache, repo, true);
        var hub = service.getStreamingHub();

        assertThat(hub.highlights()).isNotEmpty();
    }
}
