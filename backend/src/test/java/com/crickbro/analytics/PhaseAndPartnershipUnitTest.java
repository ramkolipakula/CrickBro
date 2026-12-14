package com.crickbro.analytics;

import com.crickbro.analytics.PartnershipAnalyticsService.ExtractionResult;
import com.crickbro.analytics.PhaseAnalyticsService.PhaseBounds;
import com.crickbro.cricketdata.CricketDataCacheService;
import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.DismissalType;
import com.crickbro.domain.ExtraType;
import com.crickbro.service.MatchService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhaseAndPartnershipUnitTest {

    private final PhaseAnalyticsProperties props = new PhaseAnalyticsProperties();
    private final PhaseAnalyticsService phaseService = new PhaseAnalyticsService(
            null,
            Mockito.mock(MatchService.class),
            Mockito.mock(CricketDataCacheService.class),
            props
    );
    private final PartnershipAnalyticsService partnershipService = new PartnershipAnalyticsService(
            null,
            Mockito.mock(MatchService.class),
            Mockito.mock(CricketDataCacheService.class)
    );

    @Test
    void formatSpecificPhaseBoundariesAndConfigurableOverridesWork() {
        PhaseBounds t20 = phaseService.resolveBounds(MatchFormat.T20, null, null);
        assertEquals("POWERPLAY", phaseService.classifyPhase(MatchFormat.T20, 1, 5, t20));
        assertEquals("MIDDLE", phaseService.classifyPhase(MatchFormat.T20, 1, 6, t20));
        assertEquals("MIDDLE", phaseService.classifyPhase(MatchFormat.T20, 1, 14, t20));
        assertEquals("DEATH", phaseService.classifyPhase(MatchFormat.T20, 1, 15, t20));

        PhaseBounds odi = phaseService.resolveBounds(MatchFormat.ODI, null, null);
        assertEquals("POWERPLAY", phaseService.classifyPhase(MatchFormat.ODI, 1, 9, odi));
        assertEquals("MIDDLE", phaseService.classifyPhase(MatchFormat.ODI, 1, 10, odi));
        assertEquals("MIDDLE", phaseService.classifyPhase(MatchFormat.ODI, 1, 39, odi));
        assertEquals("DEATH", phaseService.classifyPhase(MatchFormat.ODI, 1, 40, odi));

        PhaseBounds test = phaseService.resolveBounds(MatchFormat.TEST, null, null);
        assertEquals("OPENING_SPELL", phaseService.classifyPhase(MatchFormat.TEST, 1, 29, test));
        assertEquals("MIDDLE_OVERS", phaseService.classifyPhase(MatchFormat.TEST, 1, 30, test));
        assertEquals("MIDDLE_OVERS", phaseService.classifyPhase(MatchFormat.TEST, 1, 79, test));
        assertEquals("LATE_OVERS", phaseService.classifyPhase(MatchFormat.TEST, 1, 80, test));
        assertEquals("TEST_FOURTH_INNINGS", phaseService.classifyPhase(MatchFormat.TEST, 4, 5, test));

        PhaseBounds custom = phaseService.resolveBounds(MatchFormat.T20, 3, 10);
        assertEquals("MIDDLE", phaseService.classifyPhase(MatchFormat.T20, 1, 4, custom));
        assertEquals("DEATH", phaseService.classifyPhase(MatchFormat.T20, 1, 11, custom));

        assertThrows(IllegalArgumentException.class, () -> phaseService.resolveBounds(MatchFormat.T20, 10, 10));
    }

    @Test
    void partnershipReconstructionHandlesRetiredHurtOutRunOutsAndMissingNextBatter() {
        UUID mId = UUID.randomUUID();
        Instant now = Instant.now();

        List<BallEvent> balls = List.of(
                // Stand 1: A & B score 4 + 1wd = 5, then B retires hurt (not a wicket)
                new BallEvent(UUID.randomUUID(), "e1", mId, 1, 1, 0, 1, "Batter A", "Batter B", "Bowl1",
                        4, 0, ExtraType.NONE, 4, true, false, null, null, null, now),
                new BallEvent(UUID.randomUUID(), "e2", mId, 1, 2, 0, 2, "Batter A", "Batter B", "Bowl1",
                        0, 1, ExtraType.WIDE, 1, false, false, null, null, null, now),
                // Pair changes to Batter A & Batter C (RETIRED_HURT transition)
                new BallEvent(UUID.randomUUID(), "e3", mId, 1, 3, 0, 2, "Batter A", "Batter C", "Bowl1",
                        6, 0, ExtraType.NONE, 6, true, true, DismissalType.RUN_OUT, "Batter C", null, now),
                // Next delivery has Batter A & Batter D (missing next_batter resolved from next delivery, never "Next Batter")
                new BallEvent(UUID.randomUUID(), "e4", mId, 1, 4, 0, 3, "Batter A", "Batter D", "Bowl1",
                        1, 0, ExtraType.NONE, 1, true, true, DismissalType.RETIRED_OUT, "Batter A", null, now)
        );

        ExtractionResult res = partnershipService.reconstructInningsPartnerships(balls, "Batter D", "Batter E");
        assertFalse(res.partialData());
        assertEquals(3, res.partnerships().size());

        // Stand 1: ended by RETIRED_HURT, wicketNumber stays 1 for next stand
        assertEquals(1, res.partnerships().get(0).wicketNumber());
        assertEquals("RETIRED_HURT", res.partnerships().get(0).endReason());
        assertEquals(5, res.partnerships().get(0).runs());
        assertEquals(1, res.partnerships().get(0).legalBalls());
        assertFalse(res.partnerships().get(0).unbroken());

        // Stand 2: non-striker Batter C run out, wicketNumber = 1
        assertEquals(1, res.partnerships().get(1).wicketNumber());
        assertEquals("WICKET", res.partnerships().get(1).endReason());
        assertEquals(6, res.partnerships().get(1).runs());

        // Stand 3: Batter A & Batter D (resolved without fabricating "Next Batter"), ended by RETIRED_OUT
        assertEquals(2, res.partnerships().get(2).wicketNumber());
        assertEquals("Batter A", res.partnerships().get(2).batterA());
        assertEquals("Batter D", res.partnerships().get(2).batterB());
        assertEquals("RETIRED_OUT", res.partnerships().get(2).endReason());
    }

    @Test
    void partnershipReconstructionFlagsPartialDataWhenBatterNamesMissing() {
        UUID mId = UUID.randomUUID();
        Instant now = Instant.now();
        List<BallEvent> balls = List.of(
                new BallEvent(UUID.randomUUID(), "e1", mId, 1, 1, 0, 1, " ", "Batter B", "Bowl1",
                        2, 0, ExtraType.NONE, 2, true, false, null, null, null, now)
        );
        ExtractionResult res = partnershipService.reconstructInningsPartnerships(balls, null, null);
        assertTrue(res.partialData());
        assertEquals(1, res.partnerships().size());
        assertNull(res.partnerships().get(0).batterA());
        assertTrue(res.partnerships().get(0).unbroken());
    }
}
