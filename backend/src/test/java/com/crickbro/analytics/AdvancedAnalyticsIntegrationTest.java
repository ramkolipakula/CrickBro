package com.crickbro.analytics;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.historical.HistoricalRateLimiter;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AdvancedAnalyticsIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private InningsRepository inningsRepository;

    @Autowired
    private BallEventRepository ballEventRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void archivePhasesAndPartnershipsExcludePrivateAndManualMatchesAndEnforceValidation() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        String teamPub = "PubPhase-" + tag;
        String teamPriv = "PrivPhase-" + tag;
        String teamMan = "ManPhase-" + tag;

        UUID pubId = UUID.randomUUID();
        UUID privId = UUID.randomUUID();
        UUID manId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        MatchEntity pubMatch = new MatchEntity(
                pubId, teamPub, "Opp-" + tag, teamPub, "MCG", LocalDate.of(2024, 9, 1), 20,
                MatchFormat.T20, "Phase Cup", "2024", "1", MatchOutcomeType.WIN, teamPub, "Win",
                "CRICSHEET", null, "pub-" + tag, null, true, null, now, now
        );
        MatchEntity privMatch = new MatchEntity(
                privId, teamPriv, "Opp-" + tag, teamPriv, "MCG", LocalDate.of(2024, 9, 2), 20,
                MatchFormat.T20, "Phase Cup", "2024", "2", MatchOutcomeType.WIN, teamPriv, "Win",
                "CRICSHEET", ownerId.toString(), "priv-" + tag, null, false, null, now, now
        );
        privMatch.setVisibility("PRIVATE");
        MatchEntity manMatch = new MatchEntity(
                manId, teamMan, "Opp-" + tag, teamMan, "MCG", LocalDate.of(2024, 9, 3), 20,
                MatchFormat.T20, "Phase Cup", "2024", "3", MatchOutcomeType.WIN, teamMan, "Win",
                "MANUAL", UUID.randomUUID().toString(), "man-" + tag, null, false, null, now, now
        );

        matchRepository.saveAllAndFlush(List.of(pubMatch, privMatch, manMatch));
        jdbcTemplate.update(
                "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, ?, ?, NOW(), NOW()) ON CONFLICT (id) DO NOTHING",
                ownerId, "owner-" + tag + "@test.crickbro.app", "Owner " + tag
        );
        jdbcTemplate.update("UPDATE matches SET created_by_user_id = ? WHERE id = ?", ownerId, privId);
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), pubId, 1, teamPub, "Opp-" + tag, now),
                new InningsEntity(UUID.randomUUID(), privId, 1, teamPriv, "Opp-" + tag, now),
                new InningsEntity(UUID.randomUUID(), manId, 1, teamMan, "Opp-" + tag, now)
        ));
        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "p1", pubId, 1, 1, 0, 1, "BatA", "BatB", "Bowl1", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "p2", pubId, 1, 2, 16, 1, "BatB", "BatA", "Bowl2", 4, 0, ExtraType.NONE, 4, true, true, DismissalType.BOWLED, "BatB", null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "pr1", privId, 1, 1, 0, 1, "PrivBat", "PrivB", "Bowl1", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "mn1", manId, 1, 1, 0, 1, "ManBat", "ManB", "Bowl1", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now)
        ));

        mockMvc.perform(get("/api/analytics/phases").param("team", teamPub).param("format", "T20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.sessionAnalyticsAvailable").value(false))
                .andExpect(jsonPath("$.matchesEvaluated").value(1))
                .andExpect(jsonPath("$.battingVsBowling.battingRuns").value(10));

        mockMvc.perform(get("/api/analytics/phases").param("team", teamPriv))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"));

        mockMvc.perform(get("/api/analytics/phases").param("team", teamMan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"));

        mockMvc.perform(get("/api/analytics/partnerships").param("team", teamPub).param("format", "T20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.averagePartnershipBalls").value(2.0))
                .andExpect(jsonPath("$.highestPartnerships[0].runs").value(10))
                .andExpect(jsonPath("$.highestPartnerships[0].batterA").value("BatA"))
                .andExpect(jsonPath("$.highestPartnerships[0].batterB").value("BatB"));

        String ownerToken = "Bearer " + JwtTestHelper.signHs256Subject(
                ownerId.toString(), JwtTestHelper.TEST_ISSUER, List.of("authenticated"), Instant.now().plusSeconds(300));
        String otherToken = "Bearer " + JwtTestHelper.signHs256Subject(
                otherUserId.toString(), JwtTestHelper.TEST_ISSUER, List.of("authenticated"), Instant.now().plusSeconds(300));

        // M-2: Negative & positive security tests on PRIVATE match
        mockMvc.perform(get("/api/matches/{id}/phases", privId))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matches/{id}/partnerships", privId))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matches/{id}/phases", privId)
                        .header("Authorization", otherToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matches/{id}/partnerships", privId)
                        .header("Authorization", otherToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matches/{id}/phases", privId)
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
        mockMvc.perform(get("/api/matches/{id}/partnerships", privId)
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        // M-2: Direct crickbro_app (NOBYPASSRLS) database RLS assertion
        Integer nonOwnerVisibleBalls = new TransactionTemplate(transactionManager).execute(status -> {
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.queryForObject(
                    "SELECT set_config('app.current_user_id', ?, true)",
                    String.class,
                    otherUserId.toString()
            );
            return jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ball_events WHERE match_id = ?",
                    Integer.class,
                    privId
            );
        });
        assertEquals(0, nonOwnerVisibleBalls);

        // Invalid filter validation -> 400
        mockMvc.perform(get("/api/analytics/phases")
                        .param("fromDate", "2024-10-01")
                        .param("toDate", "2024-09-01"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/analytics/partnerships").param("wicketNumber", "11"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void analyticsEndpointsEnforce429RateLimit() throws Exception {
        HistoricalRateLimiter tightLimiter = new HistoricalRateLimiter(10, 1, 60);
        AnalyticsController ctrl = new AnalyticsController(
                Mockito.mock(PhaseAnalyticsService.class),
                Mockito.mock(PartnershipAnalyticsService.class),
                tightLimiter
        );
        var standalone = MockMvcBuilders.standaloneSetup(ctrl)
                .setControllerAdvice(new com.crickbro.api.GlobalExceptionHandler())
                .build();

        standalone.perform(get("/api/analytics/phases")).andExpect(status().isOk());
        standalone.perform(get("/api/analytics/phases")).andExpect(status().isTooManyRequests());
    }

    @Test
    void archivePartnershipsSplitRetiredHurtPreserveWicketNumbersAndIsolateInningsAndSuperOvers() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        String teamA = "ArchPart-" + tag;
        UUID mId = UUID.randomUUID();

        matchRepository.saveAndFlush(new MatchEntity(
                mId, teamA, "Opp-" + tag, teamA, "MCG", LocalDate.of(2024, 10, 1), 20,
                MatchFormat.T20, "Part Cup", "2024", "1", MatchOutcomeType.TIE, null, "Tie",
                "CRICSHEET", null, "ap-" + tag, null, true, null, now, now
        ));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), mId, 1, teamA, "Opp-" + tag, now),
                new InningsEntity(UUID.randomUUID(), mId, 2, "Opp-" + tag, teamA, now)
        ));
        UUID soBallId = UUID.randomUUID();
        BallEventEntity superOverBall = BallEventEntity.fromDomain(
                new BallEvent(soBallId, "so1", mId, 1, 99, 0, 1, "SO1", "SO2", "B1", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now),
                now
        );

        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "a1", mId, 1, 1, 0, 1, "BatA", "BatB", "B1", 4, 0, ExtraType.NONE, 4, true, false, null, null, null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "a2", mId, 1, 2, 0, 2, "BatA", "BatC", "B1", 6, 0, ExtraType.NONE, 6, true, true, DismissalType.RETIRED_OUT, "BatA", null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "a3", mId, 2, 1, 0, 1, "OppA", "OppB", "B2", 2, 0, ExtraType.NONE, 2, true, false, null, null, null, now), now),
                superOverBall
        ));
        jdbcTemplate.update("UPDATE ball_events SET is_super_over = TRUE, super_over_round = 1 WHERE id = ?", soBallId);

        mockMvc.perform(get("/api/analytics/partnerships").param("team", teamA).param("format", "T20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.totalPartnerships").value(3))
                .andExpect(jsonPath("$.averagePartnershipBalls").value(1.0))
                .andExpect(jsonPath("$.highestPartnerships[0].runs").value(6))
                .andExpect(jsonPath("$.highestPartnerships[0].wicketNumber").value(1));
    }
}
