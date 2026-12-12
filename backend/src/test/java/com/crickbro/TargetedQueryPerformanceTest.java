package com.crickbro;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.discovery.DiscoveryService.PlayerProfileDto;
import com.crickbro.discovery.DiscoveryService.SearchResponseDto;
import com.crickbro.discovery.DiscoveryService.TeamProfileDto;
import com.crickbro.discovery.DiscoveryService;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.historical.HistoricalModels.HistoricalScenarioSearchResponse;
import com.crickbro.historical.HistoricalModels.ScenarioQueryRequest;
import com.crickbro.historical.HistoricalScenarioService;
import com.crickbro.historical.HistoricalTacticalService;
import com.crickbro.historical.HistoricalTacticalService.TacticalSearchRequest;
import com.crickbro.historical.PlayerMatchupService;
import com.crickbro.intelligence.BowlingAllocationPredictor;
import com.crickbro.intelligence.IntelligenceModels.MatchSituation;
import com.crickbro.intelligence.WinProbabilityEvaluator;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.HistoricalTacticalEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.PlayerAliasEntity;
import com.crickbro.persistence.PlayerAliasRepository;
import com.crickbro.persistence.PlayerEntity;
import com.crickbro.persistence.PlayerMatchupStatEntity;
import com.crickbro.persistence.PlayerMatchupStatRepository;
import com.crickbro.persistence.PlayerRepository;
import com.crickbro.service.MatchService;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@SpringBootTest
class TargetedQueryPerformanceTest extends PostgresIntegrationTestSupport {

    @Autowired
    private DiscoveryService discoveryService;

    @Autowired
    private HistoricalScenarioService historicalScenarioService;

    @Autowired
    private PlayerMatchupService playerMatchupService;

    @Autowired
    private HistoricalTacticalService historicalTacticalService;

    @Autowired
    private BowlingAllocationPredictor bowlingAllocationPredictor;

    @Autowired
    private WinProbabilityEvaluator winProbabilityEvaluator;

    @Autowired
    private MatchService matchService;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private PlayerAliasRepository playerAliasRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private MatchRepository matchRepository;

    @MockitoSpyBean
    private InningsRepository inningsRepository;

    @MockitoSpyBean
    private BallEventRepository ballEventRepository;

    @MockitoSpyBean
    private PlayerMatchupStatRepository playerMatchupStatRepository;

    @MockitoSpyBean
    private HistoricalTacticalEventRepository historicalTacticalEventRepository;

    @BeforeEach
    @AfterEach
    void cleanup() {
        playerMatchupStatRepository.deleteAll();
        historicalTacticalEventRepository.deleteAll();
        ballEventRepository.deleteAll();
        inningsRepository.deleteAll();
        matchRepository.deleteAll();
        playerAliasRepository.deleteAll();
        playerRepository.deleteAll();
    }

    @Test
    void playerProfileResolvesAliasesInCanonicalMatchesWithoutScanningAllBallEvents() {
        Instant now = Instant.now();
        UUID viratId = UUID.randomUUID();
        playerRepository.saveAndFlush(new PlayerEntity(
                viratId, "ba607b88-" + viratId, "V Kohli", "V Kohli", "v kohli", "India", now, now
        ));
        playerAliasRepository.saveAndFlush(new PlayerAliasEntity(
                UUID.randomUUID(), viratId, "Virat Kohli", "virat kohli", "MANUAL", now
        ));

        UUID canonicalMatchId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                canonicalMatchId, "India", "Australia", "India", "MCG", LocalDate.of(2024, 1, 15), 20,
                MatchFormat.T20, "T20I", "2024", "1", MatchOutcomeType.WIN, "India", "India won",
                "CRICSHEET", null, "cs-" + canonicalMatchId, null, true, null, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(
                UUID.randomUUID(), canonicalMatchId, 1, "India", "Australia", now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(
                UUID.randomUUID(), canonicalMatchId, 2, "Australia", "India", now
        ));

        UUID nonCanonicalMatchId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                nonCanonicalMatchId, "India", "England", "India", "Local", LocalDate.of(2024, 2, 1), 20,
                MatchFormat.T20, "Friendly", "2024", "2", MatchOutcomeType.WIN, "India", "India won",
                "MANUAL", null, null, null, false, null, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(
                UUID.randomUUID(), nonCanonicalMatchId, 1, "India", "England", now
        ));

        UUID unrelatedMatchId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                unrelatedMatchId, "England", "New Zealand", "England", "Lords", LocalDate.of(2024, 3, 1), 20,
                MatchFormat.T20, "T20I", "2024", "3", MatchOutcomeType.WIN, "England", "England won",
                "CRICSHEET", null, "cs-" + unrelatedMatchId, null, true, null, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(
                UUID.randomUUID(), unrelatedMatchId, 1, "England", "New Zealand", now
        ));

        ballEventRepository.saveAllAndFlush(List.of(
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "k1", canonicalMatchId, 1, 1, 0, 1,
                        "V Kohli", "RG Sharma", "M Starc",
                        6, 0, ExtraType.NONE, 6, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, viratId, null, null, null
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "k2", canonicalMatchId, 2, 1, 0, 1,
                        "AJ Finch", "DA Warner", "V Kohli",
                        0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, "AJ Finch", "SPD Smith",
                        now, 0, 0, 0, 0, 0, null, null, null, viratId, null
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "k3", nonCanonicalMatchId, 1, 1, 0, 1,
                        "V Kohli", "RG Sharma", "J Archer",
                        4, 0, ExtraType.NONE, 4, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, viratId, null, null, null
                ), now),
                BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "k4", unrelatedMatchId, 1, 1, 0, 1,
                        "JC Buttler", "JJ Roy", "TA Boult",
                        4, 0, ExtraType.NONE, 4, true, false, null, null, null,
                        now, 0, 0, 0, 0, 0, null, null, null, null, null
                ), now)
        ));

        Mockito.clearInvocations(matchRepository, inningsRepository, ballEventRepository);

        PlayerProfileDto profile = discoveryService.getPlayerProfile("Virat Kohli");

        assertThat(profile.hasArchiveData()).isTrue();
        assertThat(profile.matches()).isEqualTo(1);
        assertThat(profile.runs()).isEqualTo(6);
        assertThat(profile.wickets()).isEqualTo(1);
        assertThat(profile.recentScores()).hasSize(1);
        assertThat(profile.recentScores().get(0).runs()).isEqualTo(6);

        verify(ballEventRepository, never()).findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc();
        verify(matchRepository, never()).findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();
    }

    @Test
    void historicalScenarioSearchTargetsRequestedFormatWithoutFullBallScanOrNPlusOne() {
        Instant now = Instant.now();
        UUID t20Id = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                t20Id, "India", "Australia", "India", "SCG", LocalDate.of(2024, 4, 1), 20,
                MatchFormat.T20, "T20I", "2024", "1", MatchOutcomeType.WIN, "India", "India won",
                "CRICSHEET", null, "cs-" + t20Id, null, true, null, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), t20Id, 1, "India", "Australia", now));
        inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), t20Id, 2, "Australia", "India", now));

        for (int i = 1; i <= 6; i++) {
            ballEventRepository.save(BallEventEntity.fromDomain(new BallEvent(
                    UUID.randomUUID(), "t20-" + i, t20Id, 1, i, 0, i,
                    "RG Sharma", "V Kohli", "M Starc",
                    1, 0, ExtraType.NONE, 1, true, false, null, null, null, now
            ), now));
        }

        UUID testId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                testId, "England", "Australia", "England", "Edgbaston", LocalDate.of(2023, 6, 16), 90,
                MatchFormat.TEST, "Ashes", "2023", "1", MatchOutcomeType.WIN, "Australia", "Australia won",
                "CRICSHEET", null, "cs-" + testId, null, true, 5, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), testId, 1, "England", "Australia", now));
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                UUID.randomUUID(), "test-1", testId, 1, 1, 0, 1,
                "Z Crawley", "BM Duckett", "PJ Cummins",
                4, 0, ExtraType.NONE, 4, true, false, null, null, null, now
        ), now));

        Mockito.clearInvocations(matchRepository, inningsRepository, ballEventRepository);

        HistoricalScenarioSearchResponse result = historicalScenarioService.search(
                new ScenarioQueryRequest(MatchFormat.T20, 1, 19.0, 6, null, 10, null, null, 5)
        );

        assertThat(result.matches()).isNotEmpty();
        assertThat(result.matches()).allMatch(s -> s.format() == MatchFormat.T20);
        assertThat(result.evaluatedSnapshotsCount()).isGreaterThan(0);

        verify(ballEventRepository, never()).findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc();
        verify(matchRepository, never()).findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();
        verify(ballEventRepository, never()).findByMatchIdOrderByInningsNumberAscEventSequenceAsc(any());
        verify(inningsRepository, never()).findByMatchIdOrderByInningsNumberAsc(any());
    }

    @Test
    void matchListAndDiscoveryQueriesAvoidUnboundedFullTableScans() {
        Instant now = Instant.now();
        UUID matchId = UUID.randomUUID();
        MatchEntity manualPublic = new MatchEntity(
                matchId, "India", "South Africa", "India", "Kensington Oval", LocalDate.of(2024, 6, 29), 20,
                MatchFormat.T20, "T20WC", "2024", "Final", MatchOutcomeType.WIN, "India", "India won by 7 runs",
                "MANUAL", null, null, null, false, null, now, now
        );
        manualPublic.setVisibility("PUBLIC");
        matchRepository.saveAndFlush(manualPublic);

        UUID canonicalIndiaMatchId = UUID.randomUUID();
        matchRepository.saveAndFlush(new MatchEntity(
                canonicalIndiaMatchId, "India", "Australia", "India", "MCG", LocalDate.of(2024, 1, 15), 20,
                MatchFormat.T20, "T20I", "2024", "1", MatchOutcomeType.WIN, "India", "India won",
                "CRICSHEET", null, "cs-" + canonicalIndiaMatchId, null, true, null, now, now
        ));
        inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), matchId, 1, "India", "South Africa", now));
        inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), matchId, 2, "South Africa", "India", now));
        ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                UUID.randomUUID(), "wc-1", matchId, 1, 1, 0, 1,
                "V Kohli", "RG Sharma", "M Jansen",
                4, 0, ExtraType.NONE, 4, true, false, null, null, null, now
        ), now));

        Mockito.clearInvocations(matchRepository, inningsRepository, ballEventRepository);

        var matches = matchService.listMatches();
        SearchResponseDto search = discoveryService.search("India");
        TeamProfileDto team = discoveryService.getTeamProfile("India");

        assertThat(matches).hasSize(2);
        assertThat(search.matches()).isNotEmpty();
        assertThat(team.wins()).isEqualTo(1);
        assertThat(team.matchesPlayed()).isEqualTo(1);

        verify(ballEventRepository, never()).findAllByOrderByMatchIdAscInningsNumberAscEventSequenceAsc();
        verify(inningsRepository, never()).findAll();
        verify(matchRepository, never()).findAllByOrderByCreatedAtDesc();
    }

    @Test
    void v4MigrationAddsTargetedQueryIndexes() {
        List<String> indexNames = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename IN ('ball_events', 'matches', 'reels', 'ai_conversations')",
                String.class
        );
        assertThat(indexNames).contains(
                "idx_ball_events_bowler_player_id",
                "idx_ball_events_dismissed_player_id",
                "idx_ball_events_lower_batter",
                "idx_ball_events_lower_bowler",
                "idx_ball_events_lower_dismissed_batter",
                "idx_matches_created_at",
                "idx_matches_canonical_date_created",
                "idx_reels_created_at",
                "idx_ai_conversations_updated_at"
        );
    }

    @Test
    void analyticsServicesAndWinProbabilityEvaluatorUseBoundedSqlAndBatchedLoads() {
        Instant now = Instant.now();
        for (int idx = 0; idx < 3; idx++) {
            UUID mId = UUID.randomUUID();
            matchRepository.saveAndFlush(new MatchEntity(
                    mId, "India", "Australia", "India", "MCG", LocalDate.of(2024, 1, 10 + idx), 20,
                    MatchFormat.T20, "T20I", "2024", String.valueOf(idx + 1), MatchOutcomeType.WIN, "India", "India won",
                    "CRICSHEET", null, "perf-cs-" + idx, null, true, 5, now, now
            ));
            inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), mId, 1, "India", "Australia", now));
            inningsRepository.saveAndFlush(new InningsEntity(UUID.randomUUID(), mId, 2, "Australia", "India", now));
            for (int b = 1; b <= 6; b++) {
                ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                        UUID.randomUUID(), "p1-" + idx + "-" + b, mId, 1, b, 0, b,
                        "V Kohli", "RG Sharma", "JJ Bumrah",
                        b == 1 ? 4 : 1, 0, ExtraType.NONE, b == 1 ? 4 : 1, true, false, null, null, null, now
                ), now));
            }
            ballEventRepository.saveAndFlush(BallEventEntity.fromDomain(new BallEvent(
                    UUID.randomUUID(), "p2-" + idx, mId, 2, 1, 0, 1,
                    "DA Warner", "TM Head", "JJ Bumrah",
                    1, 0, ExtraType.NONE, 1, true, false, null, null, null, now
            ), now));
            playerMatchupStatRepository.saveAndFlush(new PlayerMatchupStatEntity(
                    UUID.randomUUID(), mId, 1, null, null, "V Kohli", "JJ Bumrah",
                    4, 1, 1, 0, 1, 0, 0, 0, "{}", now
            ));
        }

        Mockito.clearInvocations(matchRepository, inningsRepository, ballEventRepository,
                playerMatchupStatRepository, historicalTacticalEventRepository);

        var matchupReport = playerMatchupService.analyzeMatchup("V Kohli", "JJ Bumrah", "T20", null, null, null, null);
        assertThat(matchupReport.runs()).isEqualTo(12);
        verify(playerMatchupStatRepository, never()).findByMatchIdIn(any());
        verify(matchRepository, never()).findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();

        historicalTacticalService.searchPrecedents(new TacticalSearchRequest(
                "T20", 1, 5.0, 100, 6, null, null, null, null, null, 5
        ));
        verify(matchRepository, never()).findByCanonicalArchiveTrueOrderByMatchDateDescCreatedAtDesc();

        bowlingAllocationPredictor.loadHistoricalPatternContext(new MatchSituation(
                "s1", "India vs Australia", MatchFormat.T20, 1, "India", "Australia",
                150, 4, 108, 20, null, null, 8.33, null, false, null, List.of(), List.of(), List.of(), "LIVE"
        ), 19);
        verify(historicalTacticalEventRepository, never()).findByFormatOrderByMatchDateDesc(any());

        var evalReport = winProbabilityEvaluator.evaluateArchive("T20");
        assertThat(evalReport.totalMatchesEvaluated()).isEqualTo(3);
        verify(inningsRepository, never()).findByMatchIdOrderByInningsNumberAsc(any());
        verify(ballEventRepository, never()).findByMatchIdOrderByInningsNumberAscEventSequenceAsc(any());
    }
}
