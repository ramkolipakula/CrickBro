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
import com.crickbro.service.CricsheetParser.CricsheetMetadata;
import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.crickbro.service.CricsheetParser.ParsedInningsMeta;
import com.crickbro.service.CricsheetParser.ParsedSuperOverEvent;
import com.crickbro.service.CricsheetParser.RawInningsSummary;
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

    private static CricsheetMetadata metaFor(MatchFormat format, String comp) {
        if (comp != null && comp.toUpperCase(java.util.Locale.ROOT).contains("INDIAN PREMIER LEAGUE")) {
            return new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, null, null, null, false);
        }
        if (format == MatchFormat.T20) {
            return new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "international", "male", "Mumbai", 6, null, null, null, null, null, false);
        }
        if (format == MatchFormat.ODI) {
            return new CricsheetMetadata("1.1.0", "2025-04-01", 1, "ODI", "international", "male", "Mumbai", 6, null, null, null, null, null, false);
        }
        return new CricsheetMetadata("1.1.0", "2025-04-01", 1, format.name(), "international", "male", "Mumbai", 6, null, null, null, null, null, false);
    }

    private static ParsedCricsheetMatch buildMatch(
            MatchFormat format,
            String competition,
            List<BallEvent> events,
            List<ParsedInningsMeta> inningsMeta,
            List<ParsedInningsMeta> soMeta
    ) {
        return buildMatch(format, competition, MatchOutcomeType.WIN, "TeamA", events, inningsMeta, soMeta, metaFor(format, competition), Map.of());
    }

    private static ParsedCricsheetMatch buildMatch(
            MatchFormat format,
            String competition,
            MatchOutcomeType outcomeType,
            String winnerTeam,
            List<BallEvent> events,
            List<ParsedInningsMeta> inningsMeta,
            List<ParsedInningsMeta> soMeta,
            CricsheetMetadata metadata,
            Map<Integer, RawInningsSummary> rawInningsSummaries
    ) {
        return new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                format == MatchFormat.ODI ? 50 : 20,
                format, competition, "2025", "1", null,
                outcomeType, winnerTeam, winnerTeam != null ? winnerTeam + " won" : "Match tied",
                Map.of(), Map.of(), inningsMeta, "sha256-test",
                events, soMeta, List.of(), List.of(), null, null, null,
                metadata, rawInningsSummaries, Map.of()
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

            // Complete 1-over match: TeamA scores 5 (4 + 1), TeamB scores 0 -> MatchEngine COMPLETED WIN TeamA by 5 runs
            MatchState state = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, fmt);
            List<BallEvent> events = new java.util.ArrayList<>();
            for (int b = 1; b <= 6; b++) {
                String striker = b <= 2 ? "BatterA" : "BatterC";
                boolean wkt = b == 2;
                int runs = b == 1 ? 4 : (b == 3 ? 1 : 0);
                BallEvent ev = new BallEvent(
                        UUID.randomUUID(), "cli-1-" + b, matchId, 1, b, 0, b,
                        striker, "BatterB", "Bowler1",
                        runs, 0, ExtraType.NONE, runs,
                        true, wkt, wkt ? DismissalType.BOWLED : null, wkt ? "BatterA" : null,
                        wkt ? "BatterC" : null, Instant.EPOCH
                );
                events.add(ev);
                state = engine.apply(state, ev);
            }
            for (int b = 1; b <= 6; b++) {
                BallEvent ev = legalBall(matchId, 2, b, 0, b, 0, false);
                events.add(ev);
                state = engine.apply(state, ev);
            }

            CricsheetMetadata baseMeta = metaFor(fmt, comp);
            CricsheetMetadata withMargin = new CricsheetMetadata(
                    baseMeta.dataVersion(), baseMeta.createdDate(), baseMeta.revision(),
                    baseMeta.matchTypeRaw(), baseMeta.teamType(), baseMeta.gender(),
                    baseMeta.city(), baseMeta.ballsPerOver(), null, null, 5, null, null, false
            );
            ParsedCricsheetMatch parsed = buildMatch(
                    fmt, comp, MatchOutcomeType.WIN, "TeamA", events,
                    List.of(
                            new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                            new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 6, false, 0)
                    ),
                    List.of(),
                    withMargin,
                    Map.of(
                            1, new RawInningsSummary(1, false, 0, "TeamA", 5, 1, 1, 6, 6, 0, false, false, false),
                            2, new RawInningsSummary(2, false, 0, "TeamB", 0, 0, 0, 6, 6, 0, false, false, false)
                    )
            );
            ReconciliationResult res = adapter.reconcileWithReplayedState(parsed, state);
            assertEquals(RecordStatus.RECONCILED, res.status());
            assertEquals(expectedBucket, res.curatedBucket());
            assertTrue(res.mlEligible());
            assertTrue(res.discrepancies().isEmpty());
        }
    }

    @Test
    void retiredHurtReconcilesCleanlyWithoutFalseCriticalMismatchInRegulationAndSuperOver() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();

        MatchState state = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        List<BallEvent> events = new java.util.ArrayList<>();
        BallEvent retiredHurt = new BallEvent(
                UUID.randomUUID(), "rh-1", matchId, 1, 1, 0, 1,
                "BatterA", "BatterB", "Bowler1",
                0, 0, ExtraType.NONE, 0, true, true, DismissalType.RETIRED_HURT,
                "BatterA", "BatterC", Instant.EPOCH
        );
        events.add(retiredHurt);
        state = engine.apply(state, retiredHurt);
        for (int b = 2; b <= 6; b++) {
            BallEvent ev = new BallEvent(
                    UUID.randomUUID(), "rh-" + b, matchId, 1, b, 0, b,
                    "BatterC", "BatterB", "Bowler1",
                    b == 2 ? 4 : 0, 0, ExtraType.NONE, b == 2 ? 4 : 0, true, false, null, null, null, Instant.EPOCH
            );
            events.add(ev);
            state = engine.apply(state, ev);
        }
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 2, b, 0, b, b == 1 ? 4 : 0, false);
            events.add(ev);
            state = engine.apply(state, ev);
        }

        BallEvent soRetiredHurt = new BallEvent(
                UUID.randomUUID(), "so-rh-1", matchId, 1, 1, 0, 1,
                "BatterA", "BatterB", "Bowler1",
                0, 0, ExtraType.NONE, 0, true, true, DismissalType.RETIRED_HURT,
                "BatterA", "BatterC", Instant.EPOCH
        );
        ParsedCricsheetMatch parsed = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied (TeamB won tiebreaker)",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 5, false, 0)
                ),
                "sha256-rh", events,
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 1)),
                List.of(soRetiredHurt),
                List.of(new ParsedSuperOverEvent(1, soRetiredHurt)),
                null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, "TeamB", null, null, null, false),
                Map.of(
                        1, new RawInningsSummary(1, false, 0, "TeamA", 4, 0, 1, 6, 6, 0, false, false, false),
                        2, new RawInningsSummary(2, false, 0, "TeamB", 4, 0, 0, 6, 6, 0, false, false, false)
                ),
                Map.of(101, new RawInningsSummary(1, true, 1, "TeamA", 0, 0, 1, 1, 1, 0, false, false, false))
        );

        ReconciliationResult res = adapter.reconcileWithReplayedState(parsed, state);
        assertEquals(RecordStatus.RECONCILED, res.status());
        assertTrue(res.mlEligible());
        assertTrue(res.discrepancies().isEmpty());
    }

    @Test
    void enforcesStrictCuratedBucketsAndQuarantinesNonSixBallPenaltyAndIncompleteMatches() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        assertEquals("IPL", adapter.classifyCuratedBucket(MatchFormat.T20, "Indian Premier League", "T20", "club", "male"));
        assertEquals("T20I", adapter.classifyCuratedBucket(MatchFormat.T20, "ICC Men's T20 World Cup", "IT20", "international", "male"));
        assertEquals("T20I", adapter.classifyCuratedBucket(MatchFormat.T20, "Bilateral Series", "T20", "international", "male"));
        assertEquals("ODI", adapter.classifyCuratedBucket(MatchFormat.ODI, "ICC Cricket World Cup", "ODI", "international", "male"));
        assertEquals("T20_DOMESTIC", adapter.classifyCuratedBucket(MatchFormat.T20, "Big Bash League", "T20", "club", "male"));
        assertEquals("ODM", adapter.classifyCuratedBucket(MatchFormat.ODI, "Domestic Cup", "ODM", "club", "male"));
        assertEquals("WOMENS", adapter.classifyCuratedBucket(MatchFormat.T20, "Women's Premier League", "T20", "club", "female"));
        assertEquals("WOMENS", adapter.classifyCuratedBucket(MatchFormat.ODI, "ICC Women's World Cup", "ODI", "international", "female"));
        assertEquals("UNKNOWN", adapter.classifyCuratedBucket(MatchFormat.T20, "Some Cup", "T20", null, null));
        assertEquals("UNKNOWN", adapter.classifyCuratedBucket(MatchFormat.ODI, "Some Cup", "ODI", null, "male"));

        // Non-six-ball overs quarantined as UNSUPPORTED_EVENT under actual format bucket
        UUID matchId = UUID.randomUUID();
        MatchEngine engine = new MatchEngine();
        BallEvent b1 = legalBall(matchId, 1, 1, 0, 1, 4, false);
        MatchState replayed = engine.apply(MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 20, MatchFormat.T20), b1);

        ParsedCricsheetMatch fiveBall = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.WIN, "TeamA",
                List.of(b1),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(),
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 5, null, null, null, null, null, false),
                Map.of()
        );
        ReconciliationResult fiveBallRes = adapter.reconcileWithReplayedState(fiveBall, replayed);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, fiveBallRes.status());
        assertEquals("IPL", fiveBallRes.curatedBucket());
        assertFalse(fiveBallRes.preserveRecord());
        assertFalse(fiveBallRes.mlEligible());

        // Innings-level penalty_runs quarantined as UNSUPPORTED_EVENT
        ParsedCricsheetMatch innPenalty = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.WIN, "TeamA",
                List.of(b1),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(),
                metaFor(MatchFormat.T20, "Indian Premier League"),
                Map.of(1, new RawInningsSummary(1, false, 0, "TeamA", 4, 0, 0, 1, 1, 0, true, false, false))
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(innPenalty, replayed).status());

        // Domestic T20, ODM, Women's, NO_RESULT, zero-delivery are EXCLUDED & preserved (mlEligible=false)
        ParsedCricsheetMatch bbl = buildMatch(
                MatchFormat.T20, "Big Bash League", MatchOutcomeType.WIN, "TeamA",
                List.of(b1), List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(), new CricsheetMetadata("1.1.0", "2025-01-01", 1, "T20", "club", "male", "Sydney", 6, null, null, null, null, null, false),
                Map.of()
        );
        ReconciliationResult bblRes = adapter.reconcileWithReplayedState(bbl, replayed);
        assertEquals(RecordStatus.EXCLUDED, bblRes.status());
        assertEquals("T20_DOMESTIC", bblRes.curatedBucket());
        assertTrue(bblRes.preserveRecord());
        assertFalse(bblRes.mlEligible());

        ParsedCricsheetMatch noResult = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.NO_RESULT, null,
                List.of(b1), List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(), metaFor(MatchFormat.T20, "Indian Premier League"), Map.of()
        );
        ReconciliationResult nrRes = adapter.reconcileWithReplayedState(noResult, replayed);
        assertEquals(RecordStatus.EXCLUDED, nrRes.status());
        assertTrue(nrRes.preserveRecord());
        assertFalse(nrRes.mlEligible());

        ParsedCricsheetMatch zeroDel = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.WIN, "TeamA",
                List.of(), List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(), metaFor(MatchFormat.T20, "Indian Premier League"), Map.of()
        );
        ReconciliationResult zdRes = adapter.reconcileWithReplayedState(zeroDel, replayed);
        assertEquals(RecordStatus.EXCLUDED, zdRes.status());
        assertTrue(zdRes.preserveRecord());
        assertFalse(zdRes.mlEligible());

        // Incomplete WIN match with no D/L method -> CRITICAL_MISMATCH; with D/L -> UNSUPPORTED_EVENT; absent_hurt -> UNSUPPORTED_EVENT
        ParsedCricsheetMatch incompleteWin = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.WIN, "TeamA",
                List.of(b1), List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(), metaFor(MatchFormat.T20, "Indian Premier League"), Map.of()
        );
        assertEquals(RecordStatus.CRITICAL_MISMATCH, adapter.reconcileWithReplayedState(incompleteWin, replayed).status());

        ParsedCricsheetMatch dlsIncomplete = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.WIN, "TeamA",
                List.of(b1), List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(), new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, "D/L", null, 5, null, null, false),
                Map.of()
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(dlsIncomplete, replayed).status());

        ParsedCricsheetMatch absentHurt = buildMatch(
                MatchFormat.T20, "Indian Premier League", MatchOutcomeType.WIN, "TeamA",
                List.of(b1), List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                List.of(), metaFor(MatchFormat.T20, "Indian Premier League"),
                Map.of(1, new RawInningsSummary(1, false, 0, "TeamA", 4, 0, 0, 1, 1, 1, false, false, false))
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(absentHurt, replayed).status());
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

        // Valid Super Over metadata + deliveries replay cleanly through MatchEngine on a completed tie
        MatchState tiedState = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        List<BallEvent> tiedEvents = new java.util.ArrayList<>();
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 1, b, 0, b, b == 1 ? 2 : 0, false);
            tiedEvents.add(ev);
            tiedState = engine.apply(tiedState, ev);
        }
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 2, b, 0, b, b == 1 ? 2 : 0, false);
            tiedEvents.add(ev);
            tiedState = engine.apply(tiedState, ev);
        }
        BallEvent soBall = new BallEvent(
                UUID.randomUUID(), "so-1", matchId, 1, 1, 0, 1,
                "BatterA", "BatterB", "Bowler1",
                6, 0, ExtraType.NONE, 6, true, false, null, null, null, Instant.now()
        );
        ParsedCricsheetMatch validSo = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied (TeamA won tiebreaker)",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 3, false, 0)
                ),
                "sha256-test",
                tiedEvents,
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 1)),
                List.of(),
                List.of(new ParsedSuperOverEvent(1, soBall)),
                null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"),
                Map.of(), Map.of()
        );
        ReconciliationResult soRes = adapter.reconcileWithReplayedState(validSo, tiedState);
        assertEquals(RecordStatus.RECONCILED, soRes.status());
        assertTrue(soRes.mlEligible());

        // Super Over with invalid round (0) is quarantined as UNSUPPORTED_EVENT
        ParsedCricsheetMatch invalidSo = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied",
                Map.of(), Map.of(),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0)),
                "sha256-test",
                tiedEvents,
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 0)),
                List.of(),
                List.of(new ParsedSuperOverEvent(0, soBall)),
                null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"),
                Map.of(), Map.of()
        );
        ReconciliationResult invalidSoRes = adapter.reconcileWithReplayedState(invalidSo, tiedState);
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
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), Map.of(), Map.of()
        );
        ReconciliationResult res = adapter.reconcileWithReplayedState(wrongOutcome, state);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, res.status());
        assertFalse(res.mlEligible());
        assertTrue(res.reasons().stream().anyMatch(r -> r.contains("Outcome type mismatch")));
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
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), Map.of(), Map.of()
        );
        ReconciliationResult res = adapter.reconcileWithReplayedState(wrongWinner, state);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, res.status());
        assertFalse(res.mlEligible());
        assertTrue(res.reasons().stream().anyMatch(r -> r.contains("Winner mismatch")));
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
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 2, null, null, false),
                Map.of(), Map.of()
        );
        ReconciliationResult res = adapter.reconcileWithReplayedState(matchingWinner, state);
        assertEquals(RecordStatus.RECONCILED, res.status());
        assertTrue(res.mlEligible());
        assertTrue(res.discrepancies().isEmpty());

        // Margin mismatch (claims 3 runs instead of 2) triggers CRITICAL_MISMATCH with diagnostic text
        ParsedCricsheetMatch wrongMargin = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 3 runs",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 7, false, 0)
                ),
                "sha256-test", events, List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 3, null, null, false),
                Map.of(), Map.of()
        );
        ReconciliationResult marginRes = adapter.reconcileWithReplayedState(wrongMargin, state);
        assertEquals(RecordStatus.CRITICAL_MISMATCH, marginRes.status());
        assertTrue(marginRes.reasons().stream().anyMatch(r -> r.contains("Win margin (runs) mismatch")));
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

    @Test
    void sharedCrossLanguageBucketClassificationFixtureMatchesJavaAdapter() throws Exception {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        java.nio.file.Path fixture = java.nio.file.Files.exists(java.nio.file.Path.of("../ml/tests/fixtures/bucket_classification_cases.json"))
                ? java.nio.file.Path.of("../ml/tests/fixtures/bucket_classification_cases.json")
                : java.nio.file.Path.of("ml/tests/fixtures/bucket_classification_cases.json");
        var mapper = new ObjectMapper();
        var cases = mapper.readTree(java.nio.file.Files.readString(fixture));
        assertTrue(cases.isArray() && cases.size() >= 10);
        for (var c : cases) {
            MatchFormat fmt = MatchFormat.valueOf(c.get("format").asText());
            String comp = c.get("competition").isNull() ? null : c.get("competition").asText();
            String rawMt = c.get("raw_match_type").isNull() ? null : c.get("raw_match_type").asText();
            String teamType = c.get("team_type").isNull() ? null : c.get("team_type").asText();
            String gender = c.get("gender").isNull() ? null : c.get("gender").asText();
            String expected = c.get("expected").asText();
            assertEquals(expected, adapter.classifyCuratedBucket(fmt, comp, rawMt, teamType, gender), "Mismatch for " + c);
        }
    }

    @Test
    void round2GuardsDlTargetOversMissingInvalidDatesAbsentHurtAllOutReplacementsNonBoundaryNoResultAndSuperOver() {
        CricsheetReconciliationAdapter adapter = new CricsheetReconciliationAdapter();
        MatchEngine engine = new MatchEngine();
        UUID matchId = UUID.randomUUID();

        // Build completed 1-over TeamA win (5-0)
        MatchState completedState = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        List<BallEvent> completeEvents = new java.util.ArrayList<>();
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 1, b, 0, b, b == 1 ? 5 : 0, false);
            completeEvents.add(ev);
            completedState = engine.apply(completedState, ev);
        }
        for (int b = 1; b <= 6; b++) {
            BallEvent ev = legalBall(matchId, 2, b, 0, b, 0, false);
            completeEvents.add(ev);
            completedState = engine.apply(completedState, ev);
        }
        Map<Integer, RawInningsSummary> okRaw = Map.of(
                1, new RawInningsSummary(1, false, 0, "TeamA", 5, 0, 0, 6, 6, 0, false, false, false),
                2, new RawInningsSummary(2, false, 0, "TeamB", 0, 0, 0, 6, 6, 0, false, false, false)
        );
        List<ParsedInningsMeta> okInnMeta = List.of(
                new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0, null),
                new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 6, false, 0, 1.0)
        );

        // 1. Completed D/L match MUST be quarantined (revised quota unrepresentable in V1-V10/ML)
        ParsedCricsheetMatch dlsCompleted = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs (D/L)",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, "D/L", null, 5, null, null, false),
                okRaw, Map.of()
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(dlsCompleted, completedState).status());

        // 2. Revised target.overs differing from info.overs MUST be quarantined
        ParsedCricsheetMatch revisedOvers = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0, null),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 6, false, 0, 15.0)
                ),
                "sha", completeEvents, List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), okRaw, Map.of()
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(revisedOvers, completedState).status());

        // 3. Shortened 1st innings with revised target.runs != inn1+1 (even without outcome.method/target.overs)
        ParsedCricsheetMatch shortenedTarget = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0, null),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 12, false, 0, null)
                ),
                "sha", completeEvents, List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), okRaw, Map.of()
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(shortenedTarget, completedState).status());

        // 4. Missing info.dates with deliveries -> UNSUPPORTED_EVENT; zero deliveries -> EXCLUDED preserved; invalid date -> UNSUPPORTED_EVENT
        ParsedCricsheetMatch datelessWithBalls = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", null,
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), okRaw, Map.of()
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(datelessWithBalls, completedState).status());

        ParsedCricsheetMatch datelessZeroBalls = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", null,
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.NO_RESULT, null, "No result",
                Map.of(), Map.of(), List.of(okInnMeta.get(0)), "sha", List.of(),
                List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), Map.of(), Map.of()
        );
        ReconciliationResult dzbRes = adapter.reconcileWithReplayedState(datelessZeroBalls, completedState);
        assertEquals(RecordStatus.EXCLUDED, dzbRes.status());
        assertTrue(dzbRes.preserveRecord());
        assertFalse(dzbRes.mlEligible());

        ParsedCricsheetMatch invalidDateZeroBalls = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", null,
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.NO_RESULT, null, "No result",
                Map.of(), Map.of(), List.of(okInnMeta.get(0)), "sha", List.of(),
                List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, null, null, null, false, true, List.of(), null),
                Map.of(), Map.of()
        );
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(invalidDateZeroBalls, completedState).status());

        // 5. Scoring-critical info.missing -> UNSUPPORTED_EVENT; whitelisted non-scoring info.missing -> RECONCILED with warnings
        ParsedCricsheetMatch missingFlagged = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 5, null, null, true, false, List.of("innings"), null),
                okRaw, Map.of()
        );
        ReconciliationResult mfRes = adapter.reconcileWithReplayedState(missingFlagged, completedState);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, mfRes.status());
        assertTrue(mfRes.reasons().stream().anyMatch(r -> r.contains("innings")));

        // Positive tests: all 4 whitelisted non-scoring fields reconcile cleanly with explicit warning provenance
        for (String nonScoringKey : List.of("umpires", "player_of_match", "reviews", "powerplays")) {
            ParsedCricsheetMatch nsMatch = new ParsedCricsheetMatch(
                    "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                    1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                    MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                    Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                    List.of(), List.of(), List.of(), null, null, null,
                    new CricsheetMetadata("1.3.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 5, null, null, true, false, List.of(nonScoringKey), null),
                    okRaw, Map.of()
            );
            assertEquals(RecordStatus.RECONCILED, adapter.reconcileWithReplayedState(nsMatch, completedState).status());
            assertTrue(adapter.extractNonScoringMissingWarnings(nsMatch).stream().anyMatch(w -> w.contains(nonScoringKey)));
        }

        // Negative tests: scoring-critical, unknown, empty, and mixed [non-scoring + scoring] stay UNSUPPORTED_EVENT
        for (List<String> badFields : List.of(
                List.<String>of(),
                List.of("deliveries"),
                List.of("outcome"),
                List.of("dates"),
                List.of("teams"),
                List.of("overs"),
                List.of("balls_per_over"),
                List.of("players"),
                List.of("registry"),
                List.of("unknown_key"),
                List.of("umpires", "innings")
        )) {
            ParsedCricsheetMatch badMiss = new ParsedCricsheetMatch(
                    "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                    1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                    MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                    Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                    List.of(), List.of(), List.of(), null, null, null,
                    new CricsheetMetadata("1.3.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 5, null, null, true, false, badFields, null),
                    okRaw, Map.of()
            );
            assertEquals(RecordStatus.UNSUPPORTED_EVENT, adapter.reconcileWithReplayedState(badMiss, completedState).status());
        }

        // 6. replacements & non_boundary -> validated via replay FIRST, then preserved as EXCLUDED (not RECONCILED)
        Map<Integer, RawInningsSummary> repNbRaw = Map.of(
                1, new RawInningsSummary(1, false, 0, "TeamA", 5, 0, 0, 6, 6, 0, false, true, true, 2, 1),
                2, new RawInningsSummary(2, false, 0, "TeamB", 0, 0, 0, 6, 6, 0, false, false, false, 0, 0)
        );
        ParsedCricsheetMatch repNbMatch = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"), repNbRaw, Map.of()
        );
        ReconciliationResult rnbRes = adapter.reconcileWithReplayedState(repNbMatch, completedState);
        assertEquals(RecordStatus.EXCLUDED, rnbRes.status());
        assertTrue(rnbRes.preserveRecord());
        assertFalse(rnbRes.mlEligible());
        assertTrue(rnbRes.reasons().stream().anyMatch(r -> r.contains("replacements")));
        assertTrue(rnbRes.reasons().stream().anyMatch(r -> r.contains("non_boundary")));

        // 7. absent_hurt 9-wicket all-out: verified raw outcome (both innings concluded) -> EXCLUDED preserved; mismatched winner -> CRITICAL_MISMATCH
        UUID ahId = UUID.randomUUID();
        MatchState ahState = MatchState.initialLimitedOvers(ahId, "TeamA", "TeamB", "TeamA", 2, MatchFormat.T20);
        List<BallEvent> ahEvents = new java.util.ArrayList<>();
        for (int b = 1; b <= 12; b++) {
            BallEvent ev = legalBall(ahId, 1, b, (b - 1) / 6, ((b - 1) % 6) + 1, b == 1 ? 6 : 0, false);
            ahEvents.add(ev);
            ahState = engine.apply(ahState, ev);
        }
        // MatchEngine automatically transitions to innings 2 after 12/12 legal balls of a 2-over match.
        for (int w = 1; w <= 9; w++) {
            String striker = "B" + w;
            String next = w < 9 ? "B" + (w + 1) : "B10";
            BallEvent wEv = new BallEvent(
                    UUID.randomUUID(), "ah-w-" + w, ahId, 2, w, (w - 1) / 6, ((w - 1) % 6) + 1,
                    striker, "B11", "A1", 0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, striker, next, Instant.EPOCH
            );
            ahEvents.add(wEv);
            ahState = engine.apply(ahState, wEv);
        }
        Map<Integer, RawInningsSummary> ahRaw = Map.of(
                1, new RawInningsSummary(1, false, 0, "TeamA", 6, 0, 0, 12, 12, 0, false, false, false),
                2, new RawInningsSummary(2, false, 0, "TeamB", 0, 9, 9, 9, 9, 1, false, false, false)
        );
        ParsedCricsheetMatch ahAllOut = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                2, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 6 runs",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0, null),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 7, false, 0, null)
                ),
                "sha", ahEvents, List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 6, null, null, false),
                ahRaw, Map.of()
        );
        ReconciliationResult ahOk = adapter.reconcileWithReplayedState(ahAllOut, ahState);
        assertEquals(RecordStatus.EXCLUDED, ahOk.status());
        assertTrue(ahOk.preserveRecord());
        assertFalse(ahOk.mlEligible());

        // absent_hurt inn1 all-out (9w+1ah) with incomplete inn2 (stopped after 1 ball, 0 wickets, < target) -> UNSUPPORTED_EVENT
        UUID ahIncId = UUID.randomUUID();
        MatchState ahIncState = MatchState.initialLimitedOvers(ahIncId, "TeamA", "TeamB", "TeamA", 20, MatchFormat.T20);
        List<BallEvent> ahIncEvents = new java.util.ArrayList<>();
        for (int w = 1; w <= 9; w++) {
            String striker = "A" + w;
            String next = w < 9 ? "A" + (w + 1) : "A10";
            BallEvent wEv = new BallEvent(
                    UUID.randomUUID(), "ahinc-w-" + w, ahIncId, 1, w, (w - 1) / 6, ((w - 1) % 6) + 1,
                    striker, "A11", "B1", w == 1 ? 4 : 0, 0, ExtraType.NONE, w == 1 ? 4 : 0, true, true, DismissalType.BOWLED, striker, next, Instant.EPOCH
            );
            ahIncEvents.add(wEv);
            ahIncState = engine.apply(ahIncState, wEv);
        }
        ahIncState = engine.concludeLimitedOversInnings(ahIncState, 5);
        BallEvent ahIncInn2 = legalBall(ahIncId, 2, 1, 0, 1, 1, false);
        ahIncEvents.add(ahIncInn2);
        ahIncState = engine.apply(ahIncState, ahIncInn2);
        ParsedCricsheetMatch ahIncMatch = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 3 runs",
                Map.of(), Map.of(),
                List.of(
                        new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, false, 0, null),
                        new ParsedInningsMeta(2, "TeamB", "TeamA", false, false, false, 5, false, 0, null)
                ),
                "sha", ahIncEvents, List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 3, null, null, false),
                Map.of(
                        1, new RawInningsSummary(1, false, 0, "TeamA", 4, 9, 9, 9, 9, 1, false, false, false),
                        2, new RawInningsSummary(2, false, 0, "TeamB", 1, 0, 0, 1, 1, 0, false, false, false)
                ),
                Map.of()
        );
        ReconciliationResult ahIncRes = adapter.reconcileWithReplayedState(ahIncMatch, ahIncState);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, ahIncRes.status());
        assertFalse(ahIncRes.preserveRecord());
        assertTrue(ahIncRes.reasons().stream().anyMatch(r -> r.contains("innings 2 stopped early")));

        // absent_hurt incomplete inn1 (1/120 balls, 0w, 0ah) with inn2 all-out -> UNSUPPORTED_EVENT
        UUID ahInc1Id = UUID.randomUUID();
        MatchState ahInc1State = MatchState.initialLimitedOvers(ahInc1Id, "TeamA", "TeamB", "TeamA", 20, MatchFormat.T20);
        List<BallEvent> ahInc1Events = new java.util.ArrayList<>();
        BallEvent ahInc1B1 = legalBall(ahInc1Id, 1, 1, 0, 1, 6, false);
        ahInc1Events.add(ahInc1B1);
        ahInc1State = engine.apply(ahInc1State, ahInc1B1);
        ahInc1State = engine.concludeLimitedOversInnings(ahInc1State, 7);
        for (int w = 1; w <= 9; w++) {
            String striker = "B" + w;
            String next = w < 9 ? "B" + (w + 1) : "B10";
            BallEvent wEv = new BallEvent(
                    UUID.randomUUID(), "ahinc1-w-" + w, ahInc1Id, 2, w, (w - 1) / 6, ((w - 1) % 6) + 1,
                    striker, "B11", "A1", 0, 0, ExtraType.NONE, 0, true, true, DismissalType.BOWLED, striker, next, Instant.EPOCH
            );
            ahInc1Events.add(wEv);
            ahInc1State = engine.apply(ahInc1State, wEv);
        }
        ParsedCricsheetMatch ahInc1Match = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                20, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 6 runs",
                Map.of(), Map.of(), ahAllOut.inningsMetadata(), "sha", ahInc1Events,
                List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, 6, null, null, false),
                Map.of(
                        1, new RawInningsSummary(1, false, 0, "TeamA", 6, 0, 0, 1, 1, 0, false, false, false),
                        2, new RawInningsSummary(2, false, 0, "TeamB", 0, 9, 9, 9, 9, 1, false, false, false)
                ),
                Map.of()
        );
        ReconciliationResult ahInc1Res = adapter.reconcileWithReplayedState(ahInc1Match, ahInc1State);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, ahInc1Res.status());
        assertTrue(ahInc1Res.reasons().stream().anyMatch(r -> r.contains("innings 1 stopped early")));

        // Mismatched winner on absent_hurt all-out -> CRITICAL_MISMATCH
        ParsedCricsheetMatch ahWrongWinner = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                2, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamB", "TeamB won",
                Map.of(), Map.of(), ahAllOut.inningsMetadata(), "sha", ahEvents,
                List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, null, null, null, null, false),
                ahRaw, Map.of()
        );
        assertEquals(RecordStatus.CRITICAL_MISMATCH, adapter.reconcileWithReplayedState(ahWrongWinner, ahState).status());

        // 8. NO_RESULT with mismatched raw totals -> CRITICAL_MISMATCH
        ParsedCricsheetMatch nrCorrupt = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.NO_RESULT, null, "No result",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(), List.of(), List.of(), null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"),
                Map.of(1, new RawInningsSummary(1, false, 0, "TeamA", 99, 0, 0, 6, 6, 0, false, false, false)),
                Map.of()
        );
        assertEquals(RecordStatus.CRITICAL_MISMATCH, adapter.reconcileWithReplayedState(nrCorrupt, completedState).status());

        // 9. Invalid tieBreakerWinner (not in teams) -> CRITICAL_MISMATCH; missing Super Over summary key -> UNSUPPORTED_EVENT
        ParsedCricsheetMatch badTbWinner = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.TIE, null, "Match tied (Ghost won tiebreaker)",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(), List.of(), List.of(), null, null, null,
                new CricsheetMetadata("1.1.0", "2025-04-01", 1, "T20", "club", "male", "Mumbai", 6, null, "Ghost", null, null, null, false),
                okRaw, Map.of()
        );
        assertEquals(RecordStatus.CRITICAL_MISMATCH, adapter.reconcileWithReplayedState(badTbWinner, completedState).status());

        BallEvent soBall = legalBall(matchId, 1, 1, 0, 1, 2, false);
        ParsedCricsheetMatch missingSoSummary = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.WIN, "TeamA", "TeamA won by 5 runs",
                Map.of(), Map.of(), okInnMeta, "sha", completeEvents,
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 1)),
                List.of(soBall),
                List.of(new ParsedSuperOverEvent(1, soBall)),
                null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"),
                okRaw,
                Map.of(102, new RawInningsSummary(2, true, 1, "TeamB", 0, 0, 0, 0, 0, 0, false, false, false))
        );
        ReconciliationResult msRes = adapter.reconcileWithReplayedState(missingSoSummary, completedState);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, msRes.status());
        assertTrue(msRes.reasons().stream().anyMatch(r -> r.contains("Missing raw Super Over summary")));

        // 10. 5-arg reconcile() applies the exact same pre-flight guards (info.missing -> UNSUPPORTED_EVENT)
        MatchState initState = MatchState.initialLimitedOvers(matchId, "TeamA", "TeamB", "TeamA", 1, MatchFormat.T20);
        assertEquals(
                RecordStatus.UNSUPPORTED_EVENT,
                adapter.reconcile(missingFlagged, engine, initState, completeEvents, Map.of()).status()
        );

        // 11. Zero regulation deliveries with non-empty Super Over deliveries -> UNSUPPORTED_EVENT (not EXCLUDED)
        ParsedCricsheetMatch zeroRegWithSo = new ParsedCricsheetMatch(
                "TeamA", "TeamB", "TeamA", "Wankhede", LocalDate.of(2025, 4, 1),
                1, MatchFormat.T20, "Indian Premier League", "2025", "1", null,
                MatchOutcomeType.NO_RESULT, null, "No result",
                Map.of(), Map.of(), okInnMeta, "sha", List.of(),
                List.of(new ParsedInningsMeta(1, "TeamA", "TeamB", false, false, false, null, true, 1)),
                List.of(soBall),
                List.of(new ParsedSuperOverEvent(1, soBall)),
                null, null, null,
                metaFor(MatchFormat.T20, "Indian Premier League"),
                Map.of(),
                Map.of(101, new RawInningsSummary(1, true, 1, "TeamA", 2, 0, 0, 1, 1, 0, false, false, false))
        );
        ReconciliationResult zeroSoRes = adapter.reconcileWithReplayedState(zeroRegWithSo, initState);
        assertEquals(RecordStatus.UNSUPPORTED_EVENT, zeroSoRes.status());
        assertFalse(zeroSoRes.preserveRecord());
        assertTrue(zeroSoRes.reasons().stream().anyMatch(r -> r.contains("Zero regulation deliveries")));
    }
}
