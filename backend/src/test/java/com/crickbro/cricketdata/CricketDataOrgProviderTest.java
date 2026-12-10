package com.crickbro.cricketdata;

import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchCentre;
import com.crickbro.cricketdata.NormalizedMatchModels.NormalizedMatchSummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

class CricketDataOrgProviderTest {

    private MockRestServiceServer mockServer;
    private CricketDataOrgProvider provider;

    @BeforeEach
    void setUp() {
        CricketApiProperties props = new CricketApiProperties(
                "cricketdata",
                "https://api.cricapi.com/v1",
                "recorded-test-key",
                2000,
                4000,
                30000,
                300000,
                180000,
                15000,
                60000
        );
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.cricapi.com/v1");
        this.mockServer = MockRestServiceServer.bindTo(builder).build();
        this.provider = new CricketDataOrgProvider(props, builder.build(), new ObjectMapper());
    }

    @Test
    void parsesLiveRecentAndUpcomingMatchesFromRecordedFixtures() throws Exception {
        String currentJson = fixture("fixtures/provider/current_matches.json");
        String upcomingJson = fixture("fixtures/provider/matches_upcoming.json");

        mockServer.expect(requestTo("https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(currentJson, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.cricapi.com/v1/matches?apikey=recorded-test-key&offset=0"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(upcomingJson, MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(currentJson, MediaType.APPLICATION_JSON));

        List<NormalizedMatchSummary> live = provider.getLiveMatches().data();
        assertThat(live).hasSize(1);
        assertThat(live.get(0).matchId()).isEqualTo("live-ipl-2026-1");
        assertThat(live.get(0).format()).isEqualTo(MatchFormat.T20);
        assertThat(live.get(0).teams()).hasSize(2);
        assertThat(live.get(0).teams().get(0).logoUrl()).isEqualTo("https://cdn.example/mi.png");

        List<NormalizedMatchSummary> upcoming = provider.getUpcomingMatches().data();
        assertThat(upcoming).hasSize(1);
        assertThat(upcoming.get(0).matchId()).isEqualTo("upcoming-t20-2026-3");
        assertThat(upcoming.get(0).category()).isEqualTo(DiscoveryCategory.UPCOMING);

        List<NormalizedMatchSummary> recent = provider.getRecentMatches().data();
        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).matchId()).isEqualTo("recent-odi-2026-2");
        assertThat(recent.get(0).format()).isEqualTo(MatchFormat.ODI);

        mockServer.verify();
    }

    @Test
    void normalizesMatchCentreScorecardBowlingQuotaAndBallByBall() throws Exception {
        String scorecardJson = fixture("fixtures/provider/match_scorecard.json");
        String squadJson = fixture("fixtures/provider/match_squad.json");
        String bbbJson = fixture("fixtures/provider/match_bbb.json");

        mockServer.expect(requestTo("https://api.cricapi.com/v1/match_scorecard?apikey=recorded-test-key&id=live-ipl-2026-1"))
                .andRespond(withSuccess(scorecardJson, MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.cricapi.com/v1/match_squad?apikey=recorded-test-key&id=live-ipl-2026-1"))
                .andRespond(withSuccess(squadJson, MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.cricapi.com/v1/match_bbb?apikey=recorded-test-key&id=live-ipl-2026-1"))
                .andRespond(withSuccess(bbbJson, MediaType.APPLICATION_JSON));

        NormalizedMatchCentre centre = provider.getLiveScore("live-ipl-2026-1").data();

        assertThat(centre.runs()).isEqualTo(160);
        assertThat(centre.wickets()).isEqualTo(5);
        assertThat(centre.overs()).isEqualTo("17.0");
        assertThat(centre.target()).isEqualTo(190);
        assertThat(centre.runsRequired()).isEqualTo(30);
        assertThat(centre.ballsRemaining()).isEqualTo(18);
        assertThat(centre.requiredRunRate()).isEqualTo(10.0);
        assertThat(centre.wicketsRemaining()).isEqualTo(5);
        assertThat(centre.ballByBallAvailable()).isTrue();
        assertThat(centre.recentDeliveries()).hasSize(2);

        var bumrah = centre.bowlingQuota().stream()
                .filter(b -> b.name().equals("JJ Bumrah"))
                .findFirst()
                .orElseThrow();
        assertThat(bumrah.legalBallsRemaining()).isEqualTo(12);
        assertThat(bumrah.oversRemaining()).isEqualTo("2.0");

        var siraj = centre.bowlingQuota().stream()
                .filter(b -> b.name().equals("Mohammed Siraj"))
                .findFirst()
                .orElseThrow();
        assertThat(siraj.legalBallsRemaining()).isEqualTo(6);
        assertThat(siraj.oversRemaining()).isEqualTo("1.0");

        mockServer.verify();
    }

    @Test
    void detectsProviderRateLimitStatusAndHttp429() {
        String limitJson = """
                {
                  "status": "failure",
                  "reason": "Daily hits limit exceeded (100/100)"
                }
                """;
        mockServer.expect(requestTo("https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0"))
                .andRespond(withSuccess(limitJson, MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.cricapi.com/v1/matches?apikey=recorded-test-key&offset=0"))
                .andRespond(withTooManyRequests());

        assertThatThrownBy(() -> provider.getLiveMatches())
                .isInstanceOf(ProviderRateLimitException.class);

        assertThatThrownBy(() -> provider.getUpcomingMatches())
                .isInstanceOf(ProviderRateLimitException.class);
    }

    @Test
    void redactsApiKeyFromTransportErrors() {
        mockServer.expect(requestTo("https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0"))
                .andRespond(withException(new IOException("Connect timeout to https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0")));
        mockServer.expect(requestTo("https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0"))
                .andRespond(withException(new IOException("Connect timeout to https://api.cricapi.com/v1/currentMatches?apikey=recorded-test-key&offset=0")));

        assertThatThrownBy(() -> provider.getLiveMatches())
                .isInstanceOf(ProviderException.class)
                .satisfies(ex -> {
                    assertThat(ex.getMessage()).doesNotContain("recorded-test-key");
                    assertThat(ex.getMessage()).contains("[REDACTED]");
                    for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
                        if (cause.getMessage() != null) {
                            assertThat(cause.getMessage()).doesNotContain("recorded-test-key");
                        }
                    }
                });

        mockServer.verify();
    }

    @Test
    void redactsApiKeyFromBallByBallUnavailableNotice() throws Exception {
        String scorecardJson = fixture("fixtures/provider/match_scorecard.json");
        String squadJson = fixture("fixtures/provider/match_squad.json");
        mockServer.expect(requestTo("https://api.cricapi.com/v1/match_scorecard?apikey=recorded-test-key&id=live-ipl-2026-1"))
                .andRespond(withSuccess(scorecardJson, MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.cricapi.com/v1/match_squad?apikey=recorded-test-key&id=live-ipl-2026-1"))
                .andRespond(withSuccess(squadJson, MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.cricapi.com/v1/match_bbb?apikey=recorded-test-key&id=live-ipl-2026-1"))
                .andRespond(withException(new IOException("Timeout on https://api.cricapi.com/v1/match_bbb?apikey=recorded-test-key&id=live-ipl-2026-1")));

        NormalizedMatchCentre centre = provider.getLiveScore("live-ipl-2026-1").data();
        assertThat(centre.ballByBallAvailable()).isFalse();
        assertThat(centre.providerNotice()).doesNotContain("recorded-test-key");
        assertThat(centre.providerNotice()).contains("[REDACTED]");

        mockServer.verify();
    }

    @Test
    void malformedOverStringsDoNotThrowNumberFormatException() {
        assertThat(MatchFormat.parseOversToLegalBalls("not-a-number")).isZero();
        assertThat(MatchFormat.parseOversToLegalBalls("12.abc")).isZero();
        assertThat(MatchFormat.parseOversToLegalBalls("  ")).isZero();
        assertThat(MatchFormat.parseOversToLegalBalls("17.4")).isEqualTo(106);
    }

    private static String fixture(String path) throws Exception {
        return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
    }
}
