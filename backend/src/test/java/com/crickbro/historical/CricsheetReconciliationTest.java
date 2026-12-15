package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.domain.MatchState;
import com.crickbro.historical.CricsheetReconciliationAdapter.QualityReport;
import com.crickbro.historical.CricsheetReconciliationAdapter.ReconciliationResult;
import com.crickbro.historical.CricsheetReconciliationAdapter.RecordStatus;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.CricsheetParser.ParsedSuperOverEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CricsheetReconciliationTest {

    private static BallEvent legalBall(UUID matchId, int inn, int seq, int over, int ball, int runs, boolean wicket) {
        return new BallEvent(
                UUID.randomUUID(), "cli-" + seq, matchId, inn, seq, over, ball,
                "BatterA", "BatterB", "Bowler1",
                runs, 0, ExtraType.NONE, runs, true, wicket, wicket ? DismissalType.BOWLED : null,
                wicket ? "BatterA" : null, null, java.time.Instant.now()
        );
    }

    private static ParsedCricsheetMatch buildMatch(
            MatchFormat format,
            String competition,
            List<BallEvent> events,
            List<ParsedInningsMeta> inningsMeta,
            List<ParsedInningsMeta> soMeta
    ) {
        return new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                format == MatchFormat.ODI ? 50 : 20,
                format, competition, "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won",
                Map.of(), Map.of(), inningsMeta, "sha256-test",
                events, soMeta, List.of(), List.of(), null, null, null
        );
    }

    @Test
    void actualMatchEngineReplayReconcilesCleanIplT20iAndOdi() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();

        for (Object[] tc : new Object[][]{
                {MatchFormat.T20, "Indian Premier League", "IPL"},
                {MatchFormat.T20, "ICC Men's T20 World Cup", "T20I"},
                {MatchFormat.ODI, "ICC Cricket World Cup", "ODI"}
        }) {
            MatchFormat fmt = (MatchFormat) tc[0];
            String comp = (String) tc[1];
            String expectedBucket = (String) tc[2];
            UUID matchId = UUID.randomUUID();
            int maxOvers = fmt == MatchFormat.ODI ? 50 : 20;

            List<BallEvent> events = List.of(
                    legalBall(matchId, 1, 1, 0, 1, 4, false),
                    legalBall(matchId, 1, 2, 0, 2, 1, true)
            );
            MatchState state = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", maxOvers, fmt);
            for (BallEvent ev : events) {
                state = engine.apply(state, ev);
            }

            ParsedCricsheetMatch parsed = buildMatch(
                    fmt, comp, events,
                    List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                    List.of()
            );
            ReconciliationResult res = adapter.reconcileWithReplayedState(parsed, state);
            assertEquals(RecordStatus.RECONCILED, res.status());
            assertEquals(expectedBucket, res.curatedBucket());
            assertTrue(res.mlEligible());
            assertTrue(res.discrepancies().isEmpty());
        }
    }

    @Test
    void detectsOneRunAndOneWicketCriticalMismatch() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();

        BallEvent b1 = legalBall(matchId, 1, 1, 0, 1, 4, false);
        MatchState replayed = engine.apply(
                MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 20, MatchFormat.T20),
                b1
        );

        // 1-run mismatch in parsed events vs replayed state
        ParsedCricsheetMatch oneRunOff = buildMatch(
                MatchFormat.T20, "Indian Premier League",
                List.of(legalBall(matchId, 1, 1, 0, 1, 5, false)),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of()
        );
        ReconciliationResult runRes = adapter.reconcileWithReplayedState(oneRunOff, replayed);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, runRes.status());
        assertFalse(runRes.mlEligible());

        // 1-wicket mismatch in parsed events vs replayed state
        ParsedCricsheetMatch oneWicketOff = buildMatch(
                MatchFormat.T20, "Indian Premier League",
                List.of(legalBall(matchId, 1, 1, 0, 1, 4, true)),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of()
        );
        ReconciliationResult wktRes = adapter.reconcileWithReplayedState(oneWicketOff, replayed);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, wktRes.status());
        assertFalse(wktRes.mlEligible());
    }

    @Test
    void quarantinesUnsupportedEventAndValidatesSuperOver() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();
        BallEvent b1 = legalBall(matchId, 1, 1, 0, 1, 2, false);
        MatchState replayed = engine.apply(
                MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 20, MatchFormat.T20),
                b1
        );

        // Unsupported innings structure (innings 3 in T20) + 1-run mismatch -> UNSUPPORTED_EVENT takes precedence, blocks ML
        ParsedCricsheetMatch unsupported = buildMatch(
                MatchFormat.T20, "Indian Premier League",
                List.of(legalBall(matchId, 1, 1, 0, 1, 3, false)),
                List.of(new ParsedInningsMeta(3, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of()
        );
        ReconciliationResult unsupRes = adapter.reconcileWithReplayedState(unsupported, replayed);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, unsupRes.status());
        assertFalse(unsupRes.mlEligible());

        // Valid Super Over metadata + deliveries replay cleanly through MatchEngine
        BallEvent soBall = new BallEvent(
                UUID.randomUUID(), "so-1", matchId, 1, 1, 0, 1,
                "BatterA", "BatterB", "Bowler1",
                6, 0, ExtraType.NONE, 6, true, false, null, null, null, Instant.now()
        );
        ParsedCricsheetMatch validSo = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied",
                Map.of(), Map.of(),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                "sha256-test",
                List.of(b1),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 1)),
                List.of(),
                List.of(new ParsedSuperOverEvent(1, soBall)),
                null, null, null
        );
        ReconciliationResult soRes = adapter.reconcileWithReplayedState(validSo, replayed);
        assertEquals(RecordStatus.RECONCILED, soRes.status());
        assertTrue(soRes.mlEligible());

        // Super Over with invalid round (0) is quarantined as UNSUPPORTED_EVENT
        ParsedCricsheetMatch invalidSo = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied",
                Map.of(), Map.of(),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                "sha256-test",
                List.of(b1),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 0)),
                List.of(),
                List.of(new ParsedSuperOverEvent(0, soBall)),
                null, null, null
        );
        ReconciliationResult invalidSoRes = adapter.reconcileWithReplayedState(invalidSo, replayed);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, invalidSoRes.status());
        assertFalse(invalidSoRes.mlEligible());
    }

    @Test
    void detectsMatchOutcomeMismatchWhenCompleted() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();

        // Play 1-over match to completion: TeamA scores 6, TeamB scores 4 -> MatchEngine outcome = WIN
        MatchState state = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        List<BallEvent> events = new java.util.ArrayList<>();
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 1, b, 0, b, b == 1 ? 6 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 2, b, 0, b, b == 1 ? 4 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }

        // Parsed match falsely claims TIE while MatchEngine completed as WIN
        ParsedCricsheetMatch wrongOutcome = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 7, false, 0)
                ),
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null
        );
        ReconciliationResult res = adapter.reconcileWithReplayedState(wrongOutcome, state);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, res.status());
        assertFalse(res.mlEligible());
    }

    @Test
    void detectsWinnerMismatchWhenOutcomeTypeMatches() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();

        // Play 1-over match to completion: TeamA scores 6, TeamB scores 4 -> MatchEngine winner = TeamA
        MatchState state = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        List<BallEvent> events = new java.util.ArrayList<>();
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 1, b, 0, b, b == 1 ? 6 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 2, b, 0, b, b == 1 ? 4 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }

        // Correct outcomeType (WIN), but wrong winnerTeam ("TeamB" instead of "TeamA")
        ParsedCricsheetMatch wrongWinner = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamB", "TeamB won",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 7, false, 0)
                ),
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null
        );
        ReconciliationResult res = adapter.reconcileWithReplayedState(wrongWinner, state);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, res.status());
        assertFalse(res.mlEligible());
    }

    @Test
    void reconcilesWhenOutcomeTypeAndWinnerTeamBothMatch() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();

        MatchState state = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        List<BallEvent> events = new java.util.ArrayList<>();
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 1, b, 0, b, b == 1 ? 6 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 2, b, 0, b, b == 1 ? 4 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }

        ParsedCricsheetMatch matchingWinner = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 2 runs",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 7, false, 0)
                ),
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null
        );
        ReconciliationResult res = adapter.reconcileWithReplayedState(matchingWinner, state);
        assertEquals(RecordStatus.RECONCILED, res.status());
        assertTrue(res.mlEligible());
        assertTrue(res.discrepancies().isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void persistsDatasetVersionCoverageJsonForAllRejectedFailedBatch() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        UUID jobId = UUID.randomUUID();
        UUID datasetId = UUID.randomUUID();
        when(jdbc.query(anyString(), any(RowMapper.class), eq(jobId))).thenReturn(List.of("RUNNING"));
        when(jdbc.query(anyString(), any(RowMapper.class), anyString())).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(UUID.class), anyString())).thenReturn(datasetId);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        HistoricalIngestionService service = new HistoricalIngestionService(
                null, null, null, null, null, null, null, null,
                txManager,
                jdbc,
                null,
                new ObjectMapper()
        );

        QualityReport report = new QualityReport();
        report.record("IPL", RecordStatus.CRITICAL_MISMATCH, null, false);
        var draft = new HistoricalIngestionService.BatchImportResponse(
                jobId, "FAILED", 0, 0, 1, List.of(), List.of("123.json: CRITICAL_MISMATCH")
        );

        var finalized = service.finalizeDatasetVersionAndJob(
                jobId,
                List.of(new HistoricalIngestionService.ImportEntry("123.json", "{\"info\":{}}")),
                List.of(),
                draft,
                UUID.randomUUID(),
                Map.of(),
                Map.of(),
                Map.of(),
                report,
                false
        );

        assertEquals("FAILED", finalized.jobStatus());
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, org.mockito.Mockito.atLeast(2)).update(sqlCaptor.capture(), argsCaptor.capture());

        boolean insertedDatasetVersion = false;
        for (int i = 0; i < sqlCaptor.getAllValues().size(); i++) {
            String sql = sqlCaptor.getAllValues().get(i);
            if (sql.contains("INSERT INTO dataset_versions")) {
                insertedDatasetVersion = true;
                Object[] args = argsCaptor.getAllValues().get(i);
                assertEquals(0, args[3]); // matches_count = 0
                String cov = (String) args[6];
                assertTrue(cov.contains("\"jobStatus\":\"FAILED\""));
                assertTrue(cov.contains("\"criticalMismatches\":1"));
                assertTrue(cov.contains("\"reconciledMatchIds\":[]"));
            }
        }
        assertTrue(insertedDatasetVersion, "All-rejected FAILED batch must still persist dataset_versions.coverage_json");
    }

    @Test
    @SuppressWarnings("unchecked")
    void qualityReportTracksReconciledIdsHashConflictsAndDenominators() {
        QualityReport report = new QualityReport();
        UUID id1 = UUID.randomUUID();
        report.record("IPL", RecordStatus.RECONCILED, id1, false);
        report.record("T20I", RecordStatus.CRITICAL_MISMATCH, null, false);
        report.record("ODI", RecordStatus.UNSUPPORTED_EVENT, null, false);
        report.record("UNKNOWN", RecordStatus.EXCLUDED, null, false);
        report.record("IPL", RecordStatus.DUPLICATE, null, true);

        assertTrue(report.allInvariantsHold());
        Map<String, Object> coverage = report.toCoverageJsonMap();
        assertEquals(5, coverage.get("totalArchiveFiles"));
        assertEquals(1, coverage.get("duplicateConflicts"));
        assertEquals(List.of(id1.toString()), coverage.get("reconciledMatchIds"));
    }
}
