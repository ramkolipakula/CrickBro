package com.crickbro.discovery;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.persistence.UserProfileEntity;
import com.crickbro.persistence.UserProfileRepository;
import com.crickbro.support.JwtTestHelper;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MatchPreviewServiceTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private UserProfileRepository userProfileRepository;

    private MatchEntity saveCompletedMatch(
            String teamA,
            String teamB,
            String battingFirst,
            String winner,
            String venue,
            LocalDate date,
            boolean canonical,
            String visibility,
            UUID ownerId
    ) {
        Instant now = Instant.now();
        MatchEntity entity = new MatchEntity(
                UUID.randomUUID(),
                teamA,
                teamB,
                battingFirst,
                venue,
                date,
                20,
                MatchFormat.T20,
                "Test Cup",
                "2026",
                null,
                MatchOutcomeType.WIN,
                winner,
                winner + " won",
                canonical ? "CRICSHEET" : "MANUAL",
                null,
                null,
                null,
                canonical,
                null,
                now,
                now
        );
        entity.setVisibility(visibility);
        entity.setCreatedByUserId(ownerId);
        return matchRepository.save(entity);
    }

    @Test
    void previewReturnsInsufficientDataWithoutFabricatedPercentagesWhenArchiveLacksMatches() throws Exception {
        String teamA = "PreviewAlpha-" + UUID.randomUUID().toString().substring(0, 6);
        String teamB = "PreviewBeta-" + UUID.randomUUID().toString().substring(0, 6);
        MatchEntity target = saveCompletedMatch(
                teamA, teamB, teamA, teamA, "Test Oval", LocalDate.of(2026, 5, 1),
                true, "PUBLIC", null
        );

        mockMvc.perform(get("/api/matches/{id}/preview", target.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.hasArchiveData").value(false))
                .andExpect(jsonPath("$.teamAWinOutlookPercent").value(nullValue()))
                .andExpect(jsonPath("$.teamBWinOutlookPercent").value(nullValue()))
                .andExpect(jsonPath("$.headToHead.totalMatches").value(0));
    }

    @Test
    void previewComputesRealFormHeadToHeadVenueAndExcludesPrivateMatches() throws Exception {
        userProfileRepository.save(new UserProfileEntity(
                JwtTestHelper.DEFAULT_USER_ID, "userA@test.crickbro.app", "User A", Instant.now(), Instant.now()
        ));
        userProfileRepository.save(new UserProfileEntity(
                JwtTestHelper.SECOND_USER_ID, "userB@test.crickbro.app", "User B", Instant.now(), Instant.now()
        ));

        String teamA = "RealSharks-" + UUID.randomUUID().toString().substring(0, 5);
        String teamB = "RealFalcons-" + UUID.randomUUID().toString().substring(0, 5);
        String venue = "Wankhede-" + UUID.randomUUID().toString().substring(0, 5);

        // 3 PUBLIC/canonical H2H matches: teamA wins 2, teamB wins 1 (chasing wins all 3)
        saveCompletedMatch(teamA, teamB, teamB, teamA, venue, LocalDate.of(2026, 4, 1), true, "PUBLIC", null);
        saveCompletedMatch(teamA, teamB, teamB, teamA, venue, LocalDate.of(2026, 4, 2), true, "PUBLIC", null);
        saveCompletedMatch(teamA, teamB, teamA, teamB, venue, LocalDate.of(2026, 4, 3), false, "PUBLIC", JwtTestHelper.DEFAULT_USER_ID);

        // 2 PRIVATE matches by User B that must NEVER leak into public aggregation
        saveCompletedMatch(teamA, teamB, teamA, teamB, venue, LocalDate.of(2026, 4, 4), false, "PRIVATE", JwtTestHelper.SECOND_USER_ID);
        saveCompletedMatch(teamA, teamB, teamA, teamB, venue, LocalDate.of(2026, 4, 5), false, "PRIVATE", JwtTestHelper.SECOND_USER_ID);

        // Target PRIVATE match owned by User B
        Instant now = Instant.now();
        MatchEntity privateMatch = new MatchEntity(
                UUID.randomUUID(), teamA, teamB, teamA, venue, LocalDate.of(2026, 4, 6),
                20, MatchFormat.T20, null, null, null,
                MatchOutcomeType.IN_PROGRESS, null, null, "MANUAL",
                null, null, null, false, null, now, now
        );
        privateMatch.setVisibility("PRIVATE");
        privateMatch.setCreatedByUserId(JwtTestHelper.SECOND_USER_ID);
        matchRepository.save(privateMatch);

        // Anonymous & User A get 403 on User B's PRIVATE match
        mockMvc.perform(get("/api/matches/{id}/preview", privateMatch.getId()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/matches/{id}/preview", privateMatch.getId())
                        .header("Authorization", JwtTestHelper.bearerToken(JwtTestHelper.DEFAULT_USER_ID)))
                .andExpect(status().isForbidden());

        // User B (owner) gets 200 with ONLY the 3 public matches aggregated (private ones excluded)
        mockMvc.perform(get("/api/matches/{id}/preview", privateMatch.getId())
                        .header("Authorization", JwtTestHelper.bearerToken(JwtTestHelper.SECOND_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.hasArchiveData").value(true))
                .andExpect(jsonPath("$.headToHead.totalMatches").value(3))
                .andExpect(jsonPath("$.headToHead.teamAWins").value(2))
                .andExpect(jsonPath("$.headToHead.teamBWins").value(1))
                .andExpect(jsonPath("$.teamAForm.recentForm", hasSize(3)))
                .andExpect(jsonPath("$.venueSummary.archivedMatches").value(3))
                .andExpect(jsonPath("$.venueSummary.chasingWins").value(3))
                .andExpect(jsonPath("$.teamAWinOutlookPercent").value(closeTo(66.7, 0.2)))
                .andExpect(jsonPath("$.teamBWinOutlookPercent").value(closeTo(33.3, 0.2)));

        // Live preview with team hints also uses the exact same public archive
        mockMvc.perform(get("/api/live-matches/live-hint-1/preview")
                        .param("teamA", teamA)
                        .param("teamB", teamB)
                        .param("format", "T20")
                        .param("venue", venue))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.headToHead.totalMatches").value(3));
    }

    @Test
    void previewMatchesVenuesWithoutAmbiguousSubstringsEnforcesQueryBoundsAndExposesCanModify() throws Exception {
        userProfileRepository.save(new UserProfileEntity(
                JwtTestHelper.DEFAULT_USER_ID, "userA@test.crickbro.app", "User A", Instant.now(), Instant.now()
        ));
        userProfileRepository.save(new UserProfileEntity(
                JwtTestHelper.SECOND_USER_ID, "userB@test.crickbro.app", "User B", Instant.now(), Instant.now()
        ));

        String uniqueSuffix = UUID.randomUUID().toString().substring(0, 6);
        String teamA = "VenueTeamA-" + uniqueSuffix;
        String teamB = "VenueTeamB-" + uniqueSuffix;
        String exactVenue = "Oval-" + uniqueSuffix;
        String ambiguousVenue = "Adelaide " + exactVenue;

        saveCompletedMatch(teamA, teamB, teamA, teamA, ambiguousVenue, LocalDate.of(2026, 4, 1), true, "PUBLIC", null);
        saveCompletedMatch(teamA, teamB, teamA, teamB, exactVenue + ", London", LocalDate.of(2026, 4, 2), true, "PUBLIC", null);

        // Venue query for exactVenue should match only "Oval-<suffix>, London" (1 match), NOT "Adelaide Oval-<suffix>"
        mockMvc.perform(get("/api/live-matches/live-venue-1/preview")
                        .param("teamA", teamA)
                        .param("teamB", teamB)
                        .param("venue", exactVenue))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueSummary.archivedMatches").value(1));

        // Oversized teamA query parameter (> 120 chars) returns 400 validation error
        mockMvc.perform(get("/api/live-matches/live-bounds-1/preview")
                        .param("teamA", "A".repeat(121))
                        .param("teamB", teamB))
                .andExpect(status().isBadRequest());

        // Public match owned by User A returns canModify=true for User A, false for User B / anonymous
        MatchEntity ownedPublic = saveCompletedMatch(
                teamA, teamB, teamA, teamA, exactVenue, LocalDate.of(2026, 4, 3),
                false, "PUBLIC", JwtTestHelper.DEFAULT_USER_ID
        );

        mockMvc.perform(get("/api/matches/{id}", ownedPublic.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canModify").value(false));

        mockMvc.perform(get("/api/matches/{id}", ownedPublic.getId())
                        .header("Authorization", JwtTestHelper.bearerToken(JwtTestHelper.SECOND_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canModify").value(false));

        mockMvc.perform(get("/api/matches/{id}", ownedPublic.getId())
                        .header("Authorization", JwtTestHelper.bearerToken(JwtTestHelper.DEFAULT_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canModify").value(true));
    }
}
