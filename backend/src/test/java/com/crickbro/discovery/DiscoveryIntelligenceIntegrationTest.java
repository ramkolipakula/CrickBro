package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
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
import com.crickbro.persistence.PlayerAliasEntity;
import com.crickbro.persistence.PlayerAliasRepository;
import com.crickbro.persistence.PlayerEntity;
import com.crickbro.persistence.PlayerMatchupStatEntity;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.crickbro.persistence.PlayerMatchupStatEntity;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.crickbro.persistence.PlayerRepository;
import com.crickbro.persistence.UserProfileEntity;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DiscoveryIntelligenceIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DiscoveryService discoveryService;

    @Autowired
    private DiscoveryComparisonService comparisonService;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private PlayerMatchupStatRepository playerMatchupStatRepository;

    @Autowired
    private PlayerAliasRepository playerAliasRepository;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private MatchRepository matchRepository;

    @MockitoSpyBean
    private InningsRepository inningsRepository;

    @MockitoSpyBean
    private BallEventRepository ballEventRepository;

    @MockitoSpyBean
    private PlayerMatchupStatRepository matchupStatRepository;

    @BeforeEach
    @AfterEach
    void cleanup() {
        matchupStatRepository.deleteAll();
        ballEventRepository.deleteAll();
        inningsRepository.deleteAll();
        matchRepository.deleteAll();
        playerAliasRepository.deleteAll();
        playerRepository.deleteAll();
    }

    @Test
    void playerAndTeamFormatSeasonSplitsHandleCricketSemanticsWithoutFullScans() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);

        UUID starId = UUID.randomUUID();
        UUID bowlerId = UUID.randomUUID();
        playerRepository.saveAllAndFlush(List.of(
                new PlayerEntity(starId, "star-" + tag, "A Star", "A Star", "a star", "TeamAlpha", now, now),
                new PlayerEntity(bowlerId, "bowl-" + tag, "B Bowler", "B Bowler", "b bowler", "TeamBeta", now, now)
        ));
        playerAliasRepository.saveAndFlush(new PlayerAliasEntity(
                UUID.randomUUID(), starId, "Alpha Star", "alpha star", "MANUAL", now
        ));

        // 1. Canonical PUBLIC T20 (2023): A Star scores 50*(26 balls, excl 1 wide), takes 1 bowled wicket + 1 run-out (not bowler-credited)
        UUID t20Id = UUID.randomUUID();
        MatchEntity t20 = new MatchEntity(
                t20Id, "TeamAlpha", "TeamBeta", "TeamAlpha", "Arena One", LocalDate.of(2023, 5, 10), 20,
                MatchFormat.T20, "T20 Trophy", "2023", "1", MatchOutcomeType.WIN, "TeamAlpha", "TeamAlpha won",
                "CRICSHEET", null, "cs-t20-" + tag, null, true, null, now, now
        );
        matchRepository.saveAndFlush(t20);
        jdbcTemplate.update("UPDATE matches SET toss_winner_team = 'TeamAlpha', toss_decision = 'bat' WHERE id = ?", t20Id);
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), t20Id, 1, "TeamAlpha", "TeamBeta", now),
                new InningsEntity(UUID.randomUUID(), t20Id, 2, "TeamBeta", "TeamAlpha", now)
        ));

        // Deliveries for T20: A Star scores 50*(9 legal balls: eight 6s + one 2) + 1 wide (not ball faced)
        List<BallEventEntity> t20Balls = new java.util.ArrayList<>();
        for (int idx = 1; idx <= 8; idx++) {
            t20Balls.add(BallEventEntity.fromDomain(new BallEvent(
                    UUID.randomUUID(), "t1-" + idx, t20Id, 1, idx, (idx - 1) / 6, ((idx - 1) % 6) + 1,
                    "A Star", "Partner", "B Bowler",
                    6, 0, ExtraType.NONE, 6, true, false, null, null, null,
                    now, 0, 0, 0, 0, 0, null, starId, null, bowlerId, null
            ), now));
        }
        t20Balls.addAll(List.of(
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "t2", t20Id, 1, 9, 1, 3,
                        "A Star", "Partner", "B Bowler",
                        2, 0, ExtraType.NONE, 2, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, starId, null, bowlerId, null
                ), now),
                // Wide ball while A Star is on strike: does NOT count as ball faced, 1 wide run conceded by B Bowler
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "t3", t20Id, 1, 10, 1, 3,
                        "A Star", "Partner", "B Bowler",
                        0, 1, ExtraType.WIDE, 1, false, false, null, null, null,
                        now, 1, 0, 0, 0, 0, null, starId, null, bowlerId, null
                ), now),
                // TeamBeta innings: A Star bowls 1 bowled wicket (bowler-credited) + 1 run-out (NOT bowler-credited) + 4 leg-byes (NOT bowler-conceded)
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "t4", t20Id, 2, 1, 0, 1,
                        "B Bowler", "BetaTwo", "A Star",
                        0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, "B Bowler", "BetaThree",
                        now, 0, 0, 0, 0, 0, null, bowlerId, null, starId, bowlerId
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "t5", t20Id, 2, 2, 0, 2,
                        "BetaThree", "BetaTwo", "A Star",
                        0, 4, ExtraType.LEG_BYE, 4, true, true, DismissalType.RUN_OUT, "BetaTwo", null,
                        now, 0, 0, 0, 4, 0, null, null, null, starId, null
                ), now)
        ));
        ballEventRepository.saveAllAndFlush(t20Balls);

        // Insert a Super Over innings & delivery directly via JDBC that MUST NOT affect career stats
        UUID soInningsId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, declared, forfeited, follow_on, is_super_over, super_over_round, created_at)
                VALUES (?, ?, 1, 'TeamAlpha', 'TeamBeta', false, false, false, true, 1, ?)
                """, soInningsId, t20Id, java.sql.Timestamp.from(now));
        jdbcTemplate.update("""
                INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, event_sequence, over_number, ball_number,
                    batter, non_striker, bowler, batter_player_id, bowler_player_id, batter_runs, extras, extra_type,
                    wides_runs, noballs_runs, byes_runs, legbyes_runs, penalty_runs, total_runs, legal_delivery, wicket,
                    is_super_over, super_over_round, event_timestamp, created_at)
                VALUES (?, 'so-1', ?, 1, 1, 0, 1, 'A Star', 'Partner', 'B Bowler', ?, ?, 6, 0, 'NONE', 0, 0, 0, 0, 0, 6, true, false, true, 1, ?, ?)
                """, UUID.randomUUID(), t20Id, starId, bowlerId, java.sql.Timestamp.from(now), java.sql.Timestamp.from(now));

        // 2. Canonical PUBLIC ODI (2024): A Star dismissed caught for 10 (1 ball), TeamBeta wins chasing
        UUID odiId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                odiId, "TeamAlpha", "TeamBeta", "TeamAlpha", "Arena Two", LocalDate.of(2024, 2, 20), 50,
                MatchFormat.ODI, "ODI Cup", "2024", "2", MatchOutcomeType.WIN, "TeamBeta", "TeamBeta won",
                "CRICSHEET", null, "cs-odi-" + tag, null, true, null, now, now
        ));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), odiId, 1, "TeamAlpha", "TeamBeta", now),
                new InningsEntity(UUID.randomUUID(), odiId, 2, "TeamBeta", "TeamAlpha", now)
        ));
        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "o1a", odiId, 1, 1, 0, 1,
                        "A Star", "Partner", "B Bowler",
                        6, 0, ExtraType.NONE, 6, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, starId, null, bowlerId, null
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "o1b", odiId, 1, 2, 0, 2,
                        "A Star", "Partner", "B Bowler",
                        4, 0, ExtraType.NONE, 4, true, true, DismissalType.CAUGHT, "A Star", "Sub",
                        now, 0, 0, 0, 0, 0, null, starId, null, bowlerId, starId
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "o2a", odiId, 2, 1, 0, 1,
                        "B Bowler", "BetaTwo", "A Star",
                        6, 0, ExtraType.NONE, 6, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, bowlerId, null, starId, null
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "o2b", odiId, 2, 2, 0, 2,
                        "B Bowler", "BetaTwo", "A Star",
                        6, 0, ExtraType.NONE, 6, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, bowlerId, null, starId, null
                ), now)
        ));

        matchupStatRepository.saveAndFlush(new PlayerMatchupStatEntity(
                UUID.randomUUID(), t20Id, 1, starId, bowlerId, "A Star", "B Bowler",
                50, 2, 2, 0, 1, 0, 0, 0, "{}", now
        ));

        Mockito.clearInvocations(matchRepository, inningsRepository, ballEventRepository);

        // Verify Player Profile (alias resolution + Super Over excluded + wide excluded from ballsFaced + run-out excluded from bowler wickets + byFormat/bySeason)
        mockMvc.perform(get("/api/discovery/players/{name}", "Alpha Star"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.hasArchiveData").value(true))
                .andExpect(jsonPath("$.matches").value(2))
                .andExpect(jsonPath("$.inningsBatted").value(2))
                .andExpect(jsonPath("$.notOuts").value(1))
                .andExpect(jsonPath("$.runs").value(60)) // 50 + 10 (Super Over 6 excluded)
                .andExpect(jsonPath("$.ballsFaced").value(11)) // 9 T20 legal + 2 ODI (wide excluded)
                .andExpect(jsonPath("$.average").value(60.0)) // 60 / 1 dismissal
                .andExpect(jsonPath("$.fifties").value(1))
                .andExpect(jsonPath("$.wickets").value(1)) // 1 bowled, run-out excluded
                .andExpect(jsonPath("$.runsConceded").value(12)) // 4 leg-byes excluded
                .andExpect(jsonPath("$.bestBowling").value("1/0"))
                .andExpect(jsonPath("$.byFormat.length()").value(2))
                .andExpect(jsonPath("$.byFormat[0].format").value("T20"))
                .andExpect(jsonPath("$.byFormat[0].runs").value(50))
                .andExpect(jsonPath("$.byFormat[0].average").doesNotExist()) // unbeaten in T20
                .andExpect(jsonPath("$.byFormat[1].format").value("ODI"))
                .andExpect(jsonPath("$.byFormat[1].runs").value(10))
                .andExpect(jsonPath("$.bySeason.length()").value(2));

        // Verify Team Profile (exact match, format/season splits, bat-first vs chase, top batters/bowlers)
        mockMvc.perform(get("/api/discovery/teams/{name}", "TeamAlpha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.matchesPlayed").value(2))
                .andExpect(jsonPath("$.wins").value(1))
                .andExpect(jsonPath("$.losses").value(1))
                .andExpect(jsonPath("$.winPercentage").value(50.0))
                .andExpect(jsonPath("$.battingFirstMatches").value(2))
                .andExpect(jsonPath("$.battingFirstWins").value(1))
                .andExpect(jsonPath("$.tossWins").value(1))
                .andExpect(jsonPath("$.byFormat.length()").value(2))
                .andExpect(jsonPath("$.bySeason.length()").value(2))
                .andExpect(jsonPath("$.topBatters[0].playerName").value("A Star"))
                .andExpect(jsonPath("$.topBowlers[0].playerName").value("A Star"));

        // Verify Player Comparison & Team Comparison
        mockMvc.perform(get("/api/discovery/compare/players")
                        .param("playerA", "Alpha Star")
                        .param("playerB", "B Bowler")
                        .param("mode", "ALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.playerA.runs").value(60))
                .andExpect(jsonPath("$.playerB.runs").value(12))
                .andExpect(jsonPath("$.headToHeadMatchup.runs").value(50));

        mockMvc.perform(get("/api/discovery/compare/teams")
                        .param("teamA", "TeamAlpha")
                        .param("teamB", "TeamBeta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.headToHead.totalMatches").value(2))
                .andExpect(jsonPath("$.headToHead.teamAWins").value(1))
                .andExpect(jsonPath("$.headToHead.teamBWins").value(1))
                .andExpect(jsonPath("$.recentMeetings.length()").value(2));

        // Verify zero full-table scans were triggered
        verify(ballEventRepository, never()).findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc();
        verify(ballEventRepository, never()).findCanonicalDeliveriesForPlayer(Mockito.any(), Mockito.any(), Mockito.anyString());
        verify(matchRepository, never()).findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();
    }

    @Test
    void enforcesAllFourCanonicalVisibilityCombinationsAndCrickbroAppRlsAndValidation() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        UUID ownerId = JwtTestHelper.DEFAULT_USER_ID;
        if (!userProfileRepository.existsById(ownerId)) {
            userProfileRepository.saveAndFlush(new UserProfileEntity(ownerId, "owner@test.local", "Owner", now, now));
        }

        // Combo 1: canonical=true, visibility=PUBLIC, source=CRICSHEET -> INCLUDED
        UUID c1Id = UUID.randomUUID();
        MatchEntity c1 = new MatchEntity(
                c1Id, "PubCanA-" + tag, "PubCanB-" + tag, "PubCanA-" + tag, "V1", LocalDate.of(2024, 1, 1), 20,
                MatchFormat.T20, "C1", "2024", "1", MatchOutcomeType.WIN, "PubCanA-" + tag, "Win",
                "CRICSHEET", null, "c1-" + tag, null, true, null, now, now
        );
        c1.setVisibility("PUBLIC");

        // Combo 2: canonical=true, visibility=PRIVATE, source=CRICSHEET -> EXCLUDED (even for owner)
        UUID c2Id = UUID.randomUUID();
        MatchEntity c2 = new MatchEntity(
                c2Id, "PrivCanA-" + tag, "PrivCanB-" + tag, "PrivCanA-" + tag, "V2", LocalDate.of(2024, 1, 2), 20,
                MatchFormat.T20, "C2", "2024", "2", MatchOutcomeType.WIN, "PrivCanA-" + tag, "Win",
                "CRICSHEET", null, "c2-" + tag, null, true, null, now, now
        );
        c2.setVisibility("PRIVATE");
        c2.setCreatedByUserId(ownerId);

        // Combo 3: canonical=false, visibility=PUBLIC, source=CRICSHEET -> EXCLUDED
        UUID c3Id = UUID.randomUUID();
        MatchEntity c3 = new MatchEntity(
                c3Id, "NonCanA-" + tag, "NonCanB-" + tag, "NonCanA-" + tag, "V3", LocalDate.of(2024, 1, 3), 20,
                MatchFormat.T20, "C3", "2024", "3", MatchOutcomeType.WIN, "NonCanA-" + tag, "Win",
                "CRICSHEET", null, "c3-" + tag, null, false, null, now, now
        );
        c3.setVisibility("PUBLIC");

        // Combo 4: canonical=false, visibility=PUBLIC, source=MANUAL (and even canonical=true + MANUAL) -> EXCLUDED
        UUID c4Id = UUID.randomUUID();
        MatchEntity c4 = new MatchEntity(
                c4Id, "ManA-" + tag, "ManB-" + tag, "ManA-" + tag, "V4", LocalDate.of(2024, 1, 4), 20,
                MatchFormat.T20, "C4", "2024", "4", MatchOutcomeType.WIN, "ManA-" + tag, "Win",
                "MANUAL", null, null, null, true, null, now, now
        );
        c4.setVisibility("PUBLIC");

        matchRepository.saveAllAndFlush(List.of(c1, c2, c3, c4));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), c1Id, 1, "PubCanA-" + tag, "PubCanB-" + tag, now),
                new InningsEntity(UUID.randomUUID(), c2Id, 1, "PrivCanA-" + tag, "PrivCanB-" + tag, now),
                new InningsEntity(UUID.randomUUID(), c3Id, 1, "NonCanA-" + tag, "NonCanB-" + tag, now),
                new InningsEntity(UUID.randomUUID(), c4Id, 1, "ManA-" + tag, "ManB-" + tag, now)
        ));
        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "k1", c1Id, 1, 1, 0, 1, "C1Bat-" + tag, "N", "C1Bowl-" + tag, 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "k2", c2Id, 1, 1, 0, 1, "C2Bat-" + tag, "N", "C2Bowl-" + tag, 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "k3", c3Id, 1, 1, 0, 1, "C3Bat-" + tag, "N", "C3Bowl-" + tag, 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "k4", c4Id, 1, 1, 0, 1, "C4Bat-" + tag, "N", "C4Bowl-" + tag, 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now)
        ));

        // Combo 1 included
        mockMvc.perform(get("/api/discovery/players/{name}", "C1Bat-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasArchiveData").value(true))
                .andExpect(jsonPath("$.runs").value(6));
        mockMvc.perform(get("/api/discovery/teams/{name}", "PubCanA-" + tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasArchiveData").value(true))
                .andExpect(jsonPath("$.wins").value(1));

        // Combos 2, 3, 4 strictly excluded even when owner JWT is attached
        String ownerAuth = JwtTestHelper.bearerToken(ownerId);
        for (String bat : List.of("C2Bat-" + tag, "C3Bat-" + tag, "C4Bat-" + tag)) {
            mockMvc.perform(get("/api/discovery/players/{name}", bat).header("Authorization", ownerAuth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasArchiveData").value(false))
                    .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"));
        }
        for (String team : List.of("PrivCanA-" + tag, "NonCanA-" + tag, "ManA-" + tag)) {
            mockMvc.perform(get("/api/discovery/teams/{name}", team).header("Authorization", ownerAuth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasArchiveData").value(false))
                    .andExpect(jsonPath("$.wins").value(0));
        }

        // Owner still retains access to own PRIVATE match via MatchController
        mockMvc.perform(get("/api/matches/" + c2Id).header("Authorization", ownerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchId").value(c2Id.toString()));
        mockMvc.perform(get("/api/matches/" + c2Id))
                .andExpect(status().isForbidden());

        // Ambiguous player protection: two distinct players with same alias/surname do NOT blend
        playerRepository.saveAllAndFlush(List.of(
                new PlayerEntity(UUID.randomUUID(), "k-a-" + tag, "A Kumar", "A Kumar", "a kumar", "Ind", now, now),
                new PlayerEntity(UUID.randomUUID(), "k-b-" + tag, "B Kumar", "B Kumar", "b kumar", "Ind", now, now)
        ));
        mockMvc.perform(get("/api/discovery/players/{name}", "Kumar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AMBIGUOUS"))
                .andExpect(jsonPath("$.hasArchiveData").value(false));

        // Validation bounds: same-player/same-team comparison, blank path vars & oversized query rejected with 400
        mockMvc.perform(get("/api/discovery/compare/players")
                        .param("playerA", "C1Bat-" + tag)
                        .param("playerB", "C1Bat-" + tag))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/discovery/compare/teams")
                        .param("teamA", "PubCanA-" + tag)
                        .param("teamB", "PubCanA-" + tag))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/discovery/players/{name}", "   "))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/discovery/teams/{name}", "   "))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/discovery/players/{name}", "x".repeat(125)))
                .andExpect(status().isBadRequest());

        // Verify crickbro_app NOBYPASSRLS isolates PRIVATE match c2Id from anonymous/other users while allowing owner
        UUID otherUserId = UUID.randomUUID();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Integer anonBalls = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ball_events WHERE match_id = ?", Integer.class, c2Id);
        });
        Integer otherBalls = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + otherUserId + "', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ball_events WHERE match_id = ?", Integer.class, c2Id);
        });
        Integer ownerBalls = tx.execute(st -> {
            st.setRollbackOnly();
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + ownerId + "', true)");
            return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ball_events WHERE match_id = ?", Integer.class, c2Id);
        });
        assertThat(anonBalls).isZero();
        assertThat(otherBalls).isZero();
        assertThat(ownerBalls).isEqualTo(1);
    }

    @Test
    void remediationEdgeCasesAliasIsolationTestInningsExtrasDismissalsAndTeamAmbiguity() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);

        // 1. Alias isolation: two distinct players sharing short name "S Sharma"
        UUID p1Id = UUID.randomUUID();
        UUID p2Id = UUID.randomUUID();
        UUID bowlId = UUID.randomUUID();
        UUID nonStrikerOutId = UUID.randomUUID();
        playerRepository.saveAllAndFlush(List.of(
                new PlayerEntity(p1Id, "p1-" + tag, "Shubham Sharma", "Shubham Sharma", "shubham sharma", "India", now, now),
                new PlayerEntity(p2Id, "p2-" + tag, "Sandeep Sharma", "Sandeep Sharma", "sandeep sharma", "India", now, now),
                new PlayerEntity(bowlId, "bw-" + tag, "Pace Bowler", "Pace Bowler", "pace bowler", "Australia", now, now),
                new PlayerEntity(nonStrikerOutId, "ns-" + tag, "Non Striker", "Non Striker", "non striker", "India", now, now)
        ));
        playerAliasRepository.saveAllAndFlush(List.of(
                new PlayerAliasEntity(UUID.randomUUID(), p1Id, "S Sharma", "s sharma", "CRICSHEET", now),
                new PlayerAliasEntity(UUID.randomUUID(), p2Id, "S Sharma", "s sharma", "CRICSHEET", now)
        ));

        // 2. Multi-innings TEST match:
        //    Innings 1: Shubham Sharma scores 10 (retired hurt -> NOT out!), Non Striker run out WITHOUT facing a ball
        //    Innings 3: Shubham Sharma scores 6 (retired out -> IS out!)
        //    Meanwhile Sandeep Sharma (p2Id) scores 6 with batter = "S Sharma" -> MUST NOT bleed into Shubham Sharma!
        //    And a legacy NULL batter_player_id row with batter = "Shubham Sharma" -> MUST still be included (4 runs)!
        UUID testMatchId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                testMatchId, "India", "Australia", "India", "SCG", LocalDate.of(2024, 1, 5), null,
                MatchFormat.TEST, "Test Tour", "2024", "1", MatchOutcomeType.WIN, "India", "India won",
                "CRICSHEET", null, "test-rem-" + tag, null, true, 5, now, now
        ));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), testMatchId, 1, "India", "Australia", now),
                new InningsEntity(UUID.randomUUID(), testMatchId, 2, "Australia", "India", now),
                new InningsEntity(UUID.randomUUID(), testMatchId, 3, "India", "Australia", now)
        ));

        ballEventRepository.saveAllAndFlush(List.of(
                // Inn 1: Shubham Sharma 6 + 4 = 10, RETIRED_HURT (not out!)
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "r1", testMatchId, 1, 1, 0, 1, "S Sharma", "Non Striker", "Pace Bowler", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, p1Id, nonStrikerOutId, bowlId, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "r2", testMatchId, 1, 2, 0, 2, "S Sharma", "Non Striker", "Pace Bowler", 4, 0, ExtraType.NONE, 4, true, true, DismissalType.RETIRED_HURT, "S Sharma", "Sub", now, 0, 0, 0, 0, 0, null, p1Id, nonStrikerOutId, bowlId, p1Id), now),
                // Inn 1: Non Striker run out while p2Id (Sandeep Sharma) is on strike -> p2Id runs MUST NOT bleed into Shubham; Non Striker gets 1 inn, 1 out, 0 balls faced!
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "r3", testMatchId, 1, 3, 0, 3, "S Sharma", "Non Striker", "Pace Bowler", 6, 0, ExtraType.NONE, 6, true, true, DismissalType.RUN_OUT, "Non Striker", "Other", now, 0, 0, 0, 0, 0, null, p2Id, nonStrikerOutId, bowlId, nonStrikerOutId), now),
                // Inn 1: Legacy NULL batter_player_id delivery for "Shubham Sharma" -> 4 runs (included in Shubham's Inn 1 -> 14 total)
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "r4", testMatchId, 1, 4, 0, 4, "Shubham Sharma", "Other", "Pace Bowler", 4, 0, ExtraType.NONE, 4, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, bowlId, null), now),
                // Inn 3: Shubham Sharma 6 runs and RETIRED_OUT -> counts as dismissal!
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "r5", testMatchId, 3, 1, 0, 1, "Shubham Sharma", "Other", "Pace Bowler", 6, 0, ExtraType.NONE, 6, true, true, DismissalType.RETIRED_OUT, "Shubham Sharma", null, now, 0, 0, 0, 0, 0, null, p1Id, null, bowlId, p1Id), now),
                // Inn 2: Legacy bowler extras checks for Pace Bowler ->
                //   legacy WIDE (wides_runs=0, extras=2) + legacy NO_BALL (noballs_runs=0, extras=1, batter=4) + BYE(4) + LEG_BYE(3) + PENALTY(5)
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "e1", testMatchId, 2, 1, 0, 1, "Opp1", "Opp2", "Pace Bowler", 0, 2, ExtraType.WIDE, 2, false, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, bowlId, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "e2", testMatchId, 2, 2, 0, 1, "Opp1", "Opp2", "Pace Bowler", 4, 1, ExtraType.NO_BALL, 5, false, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, bowlId, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "e3", testMatchId, 2, 3, 0, 1, "Opp1", "Opp2", "Pace Bowler", 0, 4, ExtraType.BYE, 4, true, false, null, null, null, now, 0, 0, 4, 0, 0, null, null, null, bowlId, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "e4", testMatchId, 2, 4, 0, 2, "Opp1", "Opp2", "Pace Bowler", 0, 5, ExtraType.PENALTY, 5, true, false, null, null, null, now, 0, 0, 0, 0, 5, null, null, null, bowlId, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "e5", testMatchId, 2, 5, 0, 3, "Opp1", "Opp2", "Pace Bowler", 0, 3, ExtraType.LEG_BYE, 3, true, false, null, null, null, now, 0, 0, 0, 3, 0, null, null, null, bowlId, null), now)
        ));

        // Verify Shubham Sharma: 2 innings batted (1 not out via RETIRED_HURT, 1 out via RETIRED_OUT), runs = 14 + 6 = 20 (NOT 26 from Sandeep!), separate Test recentScores [6, 14]
        mockMvc.perform(get("/api/discovery/players/{name}", "Shubham Sharma"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(20))
                .andExpect(jsonPath("$.inningsBatted").value(2))
                .andExpect(jsonPath("$.notOuts").value(1))
                .andExpect(jsonPath("$.average").value(20.0))
                .andExpect(jsonPath("$.recentScores.length()").value(2))
                .andExpect(jsonPath("$.recentScores[0].runs").value(6))
                .andExpect(jsonPath("$.recentScores[1].runs").value(14));

        // Verify Non Striker: 1 innings batted, 0 balls faced, 1 dismissal (run out), null average -> 0 runs
        mockMvc.perform(get("/api/discovery/players/{name}", "Non Striker"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inningsBatted").value(1))
                .andExpect(jsonPath("$.notOuts").value(0))
                .andExpect(jsonPath("$.ballsFaced").value(0))
                .andExpect(jsonPath("$.runs").value(0))
                .andExpect(jsonPath("$.average").value(0.0));

        // Verify Pace Bowler: 0 wickets (RETIRED_HURT, RUN_OUT, RETIRED_OUT do NOT credit bowler),
        // legal balls = 5 (Inn1: r1..r4 + Inn3: r5) + 3 (Inn2: e3, e4, e5; e1 WIDE & e2 NO_BALL not legal) = 8 legal balls,
        // runsConceded = 20 (Shubham) + 6 (Sandeep) + 2 (legacy WIDE) + 4+1 (legacy NO_BALL) = 33 (BYE 4, LEG_BYE 3 & PENALTY 5 excluded)
        mockMvc.perform(get("/api/discovery/players/{name}", "Pace Bowler"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wickets").value(0))
                .andExpect(jsonPath("$.bowlingBalls").value(8))
                .andExpect(jsonPath("$.runsConceded").value(33));

        // Verify Opp1 ballsFaced: e1(WIDE excluded), e2(NO_BALL counted), e3(BYE counted), e4(PENALTY counted), e5(LEG_BYE counted) = 4 ballsFaced
        mockMvc.perform(get("/api/discovery/players/{name}", "Opp1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs").value(4))
                .andExpect(jsonPath("$.ballsFaced").value(4));

        // 3. Prefix team isolation ("India" vs "India A") & Duplicate short_name ambiguity
        UUID indiaAId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                indiaAId, "India A", "Australia A", "India A", "Optus", LocalDate.of(2024, 2, 1), 50,
                MatchFormat.ODI, "A Tour", "2024", "1", MatchOutcomeType.WIN, "India A", "India A won",
                "CRICSHEET", null, "inda-" + tag, null, true, null, now, now
        ));

        mockMvc.perform(get("/api/discovery/teams/{name}", "India"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchesPlayed").value(1))
                .andExpect(jsonPath("$.wins").value(1))
                .andExpect(jsonPath("$.fixtures[0].title").value("India vs Australia"));

        jdbcTemplate.update(
                "INSERT INTO teams (id, name, normalized_name, short_name, created_at, updated_at) VALUES (?, 'DupOne', 'dupone', 'DUP', ?, ?), (?, 'DupTwo', 'duptwo', 'DUP', ?, ?) ON CONFLICT (normalized_name) DO NOTHING",
                UUID.randomUUID(), java.sql.Timestamp.from(now), java.sql.Timestamp.from(now),
                UUID.randomUUID(), java.sql.Timestamp.from(now), java.sql.Timestamp.from(now)
        );
        mockMvc.perform(get("/api/discovery/teams/{name}", "DUP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AMBIGUOUS"))
                .andExpect(jsonPath("$.hasArchiveData").value(false))
                .andExpect(jsonPath("$.ambiguousTeamCandidates.length()").value(2));
        mockMvc.perform(get("/api/discovery/compare/teams").param("teamA", "DUP").param("teamB", "India"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AMBIGUOUS"));
    }

    @Test
    void rateLimiterBlocksExcessiveComparisonRequestsWith429() throws Exception {
        HistoricalRateLimiter tightLimiter = new HistoricalRateLimiter(10, 2, 60);
        DiscoveryController tightController = new DiscoveryController(
                discoveryService,
                comparisonService,
                Mockito.mock(SeriesIntelligenceService.class),
                Mockito.mock(MatchPreviewService.class),
                tightLimiter
        );
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(tightController)
                .setControllerAdvice(new com.crickbro.api.GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/discovery/compare/teams").param("teamA", "Alpha").param("teamB", "Beta"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/discovery/compare/teams").param("teamA", "Alpha").param("teamB", "Beta"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/discovery/compare/teams").param("teamA", "Alpha").param("teamB", "Beta"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void seasonScopedPlayerComparisonIsolatesHeadToHeadAndLeaderboardsPreserveDistinctIdsAndLegacyRows() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);

        // M-1: Season-scoped comparison H2H isolation
        UUID batId = UUID.randomUUID();
        UUID bowlId = UUID.randomUUID();
        String batName = "Bat Season " + tag;
        String bowlName = "Bowl Season " + tag;
        playerRepository.saveAllAndFlush(List.of(
                new PlayerEntity(batId, "ms-bat-" + tag, batName, batName, batName.toLowerCase(), "India", now, now),
                new PlayerEntity(bowlId, "ms-bowl-" + tag, bowlName, bowlName, bowlName.toLowerCase(), "Australia", now, now)
        ));

        UUID m2023Id = UUID.randomUUID();
        UUID m2024BatId = UUID.randomUUID();
        UUID m2024BowlId = UUID.randomUUID();
        matchRepository.saveAllAndFlush(List.of(
                new MatchEntity(m2023Id, "TeamX-" + tag, "TeamY-" + tag, "TeamX-" + tag, "MCG", LocalDate.of(2023, 5, 1), 20,
                        MatchFormat.T20, "Season Cup", "2023", "1", MatchOutcomeType.WIN, "TeamX-" + tag, "Win",
                        "CRICSHEET", null, "m23-" + tag, null, true, null, now, now),
                new MatchEntity(m2024BatId, "TeamX-" + tag, "TeamZ-" + tag, "TeamX-" + tag, "MCG", LocalDate.of(2024, 5, 1), 20,
                        MatchFormat.T20, "Season Cup", "2024", "2", MatchOutcomeType.WIN, "TeamX-" + tag, "Win",
                        "CRICSHEET", null, "m24a-" + tag, null, true, null, now, now),
                new MatchEntity(m2024BowlId, "TeamW-" + tag, "TeamY-" + tag, "TeamW-" + tag, "SCG", LocalDate.of(2024, 5, 2), 20,
                        MatchFormat.T20, "Season Cup", "2024", "3", MatchOutcomeType.WIN, "TeamY-" + tag, "Win",
                        "CRICSHEET", null, "m24b-" + tag, null, true, null, now, now)
        ));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), m2023Id, 1, "TeamX-" + tag, "TeamY-" + tag, now),
                new InningsEntity(UUID.randomUUID(), m2024BatId, 1, "TeamX-" + tag, "TeamZ-" + tag, now),
                new InningsEntity(UUID.randomUUID(), m2024BowlId, 1, "TeamW-" + tag, "TeamY-" + tag, now)
        ));
        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "s23-1", m2023Id, 1, 1, 0, 1, batName, "N", bowlName, 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, batId, null, bowlId, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "s24-1", m2024BatId, 1, 1, 0, 1, batName, "N", "OtherBowl", 4, 0, ExtraType.NONE, 4, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, batId, null, null, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "s24-2", m2024BowlId, 1, 1, 0, 1, "OtherBat", "N", bowlName, 1, 0, ExtraType.NONE, 1, true, true, DismissalType.BOWLED, "OtherBat", null, now, 0, 0, 0, 0, 0, null, null, null, bowlId, null), now)
        ));
        playerMatchupStatRepository.saveAndFlush(new PlayerMatchupStatEntity(
                UUID.randomUUID(), m2023Id, 1, batId, bowlId, batName, bowlName,
                6, 1, 1, 0, 0, 0, 0, 1, "{}", now
        ));

        // Season 2024 comparison: both players have 2024 career data, but 2023 H2H MUST NOT leak into 2024!
        mockMvc.perform(get("/api/discovery/compare/players")
                        .param("playerA", batName)
                        .param("playerB", bowlName)
                        .param("format", "T20")
                        .param("season", "2024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.playerA.runs").value(4))
                .andExpect(jsonPath("$.playerB.wickets").value(1))
                .andExpect(jsonPath("$.headToHeadMatchup").doesNotExist());

        // Season omitted (null): 2023 H2H is preserved
        mockMvc.perform(get("/api/discovery/compare/players")
                        .param("playerA", batName)
                        .param("playerB", bowlName)
                        .param("format", "T20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headToHeadMatchup.runs").value(6));

        // L-1: Team leaderboard isolates distinct players.id sharing identical display_name AND legacy NULL-ID rows
        UUID dupA = UUID.randomUUID();
        UUID dupB = UUID.randomUUID();
        String sharedDisplay = "A Singh " + tag;
        playerRepository.saveAllAndFlush(List.of(
                new PlayerEntity(dupA, "da-" + tag, "A Singh One " + tag, sharedDisplay, ("a singh one " + tag), "TeamL", now, now),
                new PlayerEntity(dupB, "db-" + tag, "A Singh Two " + tag, sharedDisplay, ("a singh two " + tag), "TeamL", now, now)
        ));
        UUID leaderMatchId = UUID.randomUUID();
        String leaderTeam = "LeaderTeam-" + tag;
        matchRepository.saveAndFlush(new MatchEntity(
                leaderMatchId, leaderTeam, "Opp-" + tag, leaderTeam, "V", LocalDate.of(2024, 6, 1), 20,
                MatchFormat.T20, "Cup", "2024", "1", MatchOutcomeType.WIN, leaderTeam, "Win",
                "CRICSHEET", null, "ml-" + tag, null, true, null, now, now
        ));
        inningsRepository.saveAllAndFlush(List.of(
                new InningsEntity(UUID.randomUUID(), leaderMatchId, 1, leaderTeam, "Opp-" + tag, now),
                new InningsEntity(UUID.randomUUID(), leaderMatchId, 2, "Opp-" + tag, leaderTeam, now)
        ));
        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lb1", leaderMatchId, 1, 1, 0, 1, "A Singh One", "N", "OB", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, dupA, null, null, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lb2", leaderMatchId, 1, 2, 0, 2, "A Singh Two", "N", "OB", 4, 0, ExtraType.NONE, 4, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, dupB, null, null, null), now),
                // Legacy NULL-ID rows with same display string (two balls -> 2 + 1 = 3 runs aggregated together, NOT merged with dupA/dupB!)
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lb3", leaderMatchId, 1, 3, 0, 3, sharedDisplay, "N", "OB", 2, 0, ExtraType.NONE, 2, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, null, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lb4", leaderMatchId, 1, 4, 0, 4, sharedDisplay.toLowerCase(), "N", "OB", 1, 0, ExtraType.NONE, 1, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, null, null), now),
                // Bowlers: dupA, dupB, and legacy NULL-ID bowler all sharing sharedDisplay
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lw1", leaderMatchId, 2, 1, 0, 1, "OBat", "N", "A Singh One", 0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, "OBat", null, now, 0, 0, 0, 0, 0, null, null, null, dupA, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lw2", leaderMatchId, 2, 2, 0, 2, "OBat2", "N", "A Singh Two", 0, 0, ExtraType.NONE, 0, true, true, DismissalType.CAUGHT, "OBat2", null, now, 0, 0, 0, 0, 0, null, null, null, dupB, null), now),
                BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "lw3", leaderMatchId, 2, 3, 0, 3, "OBat3", "N", sharedDisplay, 1, 0, ExtraType.NONE, 1, true, false, null, null, null, now, 0, 0, 0, 0, 0, null, null, null, null, null), now)
        ));

        mockMvc.perform(get("/api/discovery/teams/{name}", leaderTeam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topBatters.length()").value(3))
                .andExpect(jsonPath("$.topBatters[0].primaryValue").value(6))
                .andExpect(jsonPath("$.topBatters[1].primaryValue").value(4))
                .andExpect(jsonPath("$.topBatters[2].primaryValue").value(3))
                .andExpect(jsonPath("$.topBowlers.length()").value(3));
    }
}
