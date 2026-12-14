package com.crickbro.historical;

import com.crickbro.cricketdata.MatchFormat;
import com.crickbro.domain.BallEvent;
import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchOutcomeType;
import com.crickbro.persistence.BallEventEntity;
import com.crickbro.persistence.BallEventRepository;
import com.crickbro.persistence.InningsEntity;
import com.crickbro.persistence.InningsRepository;
import com.crickbro.persistence.MatchEntity;
import com.crickbro.persistence.MatchRepository;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class VenueAnalyticsIntegrationTest extends PostgresIntegrationTestSupport {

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

    @Test
    void venueAnalyticsEnforcesExactResolutionSampleThresholdsAndPrivateManualIsolation() throws Exception {
        Instant now = Instant.now();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        UUID mcgId = UUID.randomUUID();
        UUID junctionId = UUID.randomUUID();
        String mcgName = "Melbourne Cricket Ground " + tag;
        String junctionName = "Junction Oval, Melbourne " + tag;

        jdbcTemplate.update(
                "INSERT INTO venues (id, name, normalized_name, city, country, created_at, updated_at) VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                mcgId, mcgName, mcgName.toLowerCase(), "Melbourne", "Australia"
        );
        jdbcTemplate.update(
                "INSERT INTO venues (id, name, normalized_name, city, country, created_at, updated_at) VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                junctionId, junctionName, junctionName.toLowerCase(), "Melbourne", "Australia"
        );

        // Seed 5 decided PUBLIC matches at MCG (early descriptive threshold -> PARTIAL_DATA)
        List<MatchEntity> matches = new ArrayList<>();
        List<InningsEntity> innings = new ArrayList<>();
        List<BallEventEntity> balls = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID mId = UUID.randomUUID();
            MatchEntity m = new MatchEntity(
                    mId, "TeamA-" + tag, "TeamB-" + tag, "TeamA-" + tag, mcgName, LocalDate.of(2024, 1, 1 + i), 20,
                    MatchFormat.T20, "Venue Cup", "2024", String.valueOf(i + 1),
                    MatchOutcomeType.WIN, "TeamA-" + tag, "Win",
                    "CRICSHEET", null, "mcg-" + tag + "-" + i, null, true, null, now, now
            );
            matches.add(m);
            innings.add(new InningsEntity(UUID.randomUUID(), mId, 1, "TeamA-" + tag, "TeamB-" + tag, now));
            innings.add(new InningsEntity(UUID.randomUUID(), mId, 2, "TeamB-" + tag, "TeamA-" + tag, now));
            balls.add(BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "v1-" + i, mId, 1, 1, 0, 1, "BatA", "BatB", "Bowl1", 6, 0, ExtraType.NONE, 6, true, false, null, null, null, now), now));
            balls.add(BallEventEntity.fromDomain(new BallEvent(UUID.randomUUID(), "v2-" + i, mId, 2, 1, 0, 1, "BatC", "BatD", "Bowl2", 4, 0, ExtraType.NONE, 4, true, false, null, null, null, now), now));
        }

        // Seed 1 PRIVATE and 1 MANUAL match at Junction Oval -> must be excluded
        UUID privId = UUID.randomUUID();
        MatchEntity priv = new MatchEntity(
                privId, "PrivA-" + tag, "PrivB-" + tag, "PrivA-" + tag, junctionName, LocalDate.of(2024, 2, 1), 20,
                MatchFormat.T20, "Priv Cup", "2024", "1", MatchOutcomeType.WIN, "PrivA-" + tag, "Win",
                "CRICSHEET", null, "priv-" + tag, null, false, null, now, now
        );
        priv.setVisibility("PRIVATE");
        matches.add(priv);

        matchRepository.saveAllAndFlush(matches);
        inningsRepository.saveAllAndFlush(innings);
        ballEventRepository.saveAllAndFlush(balls);
        for (int i = 0; i < 5; i++) {
            jdbcTemplate.update("UPDATE matches SET venue_id = ? WHERE cricsheet_match_id = ?", mcgId, "mcg-" + tag + "-" + i);
        }
        jdbcTemplate.update("UPDATE matches SET venue_id = ? WHERE id = ?", junctionId, privId);

        // 5 decided matches -> PARTIAL_DATA (early descriptive sample), paceVsSpinAvailable == false
        mockMvc.perform(get("/api/historical/venues/{venueKey}/analytics", mcgId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIAL_DATA"))
                .andExpect(jsonPath("$.decidedMatches").value(5))
                .andExpect(jsonPath("$.earlyDescriptiveThreshold").value(5))
                .andExpect(jsonPath("$.comparativeThreshold").value(15))
                .andExpect(jsonPath("$.avgFirstInningsScore").value(6.0))
                .andExpect(jsonPath("$.avgSecondInningsScore").value(4.0))
                .andExpect(jsonPath("$.paceVsSpinAvailable").value(false));

        // Exact resolution: "Melbourne" does not substring-match MCG
        mockMvc.perform(get("/api/historical/venues/{venueKey}/analytics", "Melbourne"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"));

        // Private match at Junction Oval is excluded
        mockMvc.perform(get("/api/historical/venues/{venueKey}/analytics", junctionId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.matchesEvaluated").value(0));

        // Directory lists MCG and excludes Junction Oval (which only had a private match)
        mockMvc.perform(get("/api/historical/venues").param("q", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].venueId").value(mcgId.toString()));

        // Ties and draws do NOT inflate decidedMatches across 5 or 15 thresholds
        UUID lordsId = UUID.randomUUID();
        String lordsName = "Lord's " + tag;
        jdbcTemplate.update(
                "INSERT INTO venues (id, name, normalized_name, city, country, created_at, updated_at) VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                lordsId, lordsName, lordsName.toLowerCase(), "London", "England"
        );
        List<MatchEntity> lordsMatches = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            lordsMatches.add(new MatchEntity(
                    UUID.randomUUID(), "Eng-" + tag, "Aus-" + tag, "Eng-" + tag, lordsName, LocalDate.of(2024, 5, 1 + i), 50,
                    MatchFormat.ODI, "Ashes", "2024", String.valueOf(i + 1), MatchOutcomeType.WIN, "Eng-" + tag, "Win",
                    "CRICSHEET", null, "lords-w-" + tag + "-" + i, null, true, null, now, now
            ));
        }
        lordsMatches.add(new MatchEntity(
                UUID.randomUUID(), "Eng-" + tag, "Aus-" + tag, "Eng-" + tag, lordsName, LocalDate.of(2024, 5, 10), 50,
                MatchFormat.ODI, "Ashes", "2024", "5", MatchOutcomeType.TIE, null, "Tie",
                "CRICSHEET", null, "lords-t-" + tag, null, true, null, now, now
        ));
        lordsMatches.add(new MatchEntity(
                UUID.randomUUID(), "Eng-" + tag, "Aus-" + tag, "Eng-" + tag, lordsName, LocalDate.of(2024, 5, 11), null,
                MatchFormat.TEST, "Ashes", "2024", "6", MatchOutcomeType.DRAW, null, "Draw",
                "CRICSHEET", null, "lords-d-" + tag, null, true, null, now, now
        ));
        matchRepository.saveAllAndFlush(lordsMatches);
        jdbcTemplate.update("UPDATE matches SET venue_id = ? WHERE cricsheet_match_id LIKE ?", lordsId, "lords-%-" + tag + "%");

        // 4 WIN + 1 TIE + 1 DRAW -> matchesEvaluated=6, decidedMatches=4, completedNonDecidedMatches=2 -> INSUFFICIENT_DATA
        mockMvc.perform(get("/api/historical/venues/{venueKey}/analytics", lordsId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.matchesEvaluated").value(6))
                .andExpect(jsonPath("$.decidedMatches").value(4))
                .andExpect(jsonPath("$.completedNonDecidedMatches").value(2));

        // Add 11 more WINs (total 15 WINs) -> transitions to READY with comparative character label
        List<MatchEntity> extraWins = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            extraWins.add(new MatchEntity(
                    UUID.randomUUID(), "Eng-" + tag, "Aus-" + tag, "Eng-" + tag, lordsName, LocalDate.of(2024, 6, 1 + i), 50,
                    MatchFormat.ODI, "Ashes", "2024", String.valueOf(10 + i), MatchOutcomeType.WIN, "Eng-" + tag, "Win",
                    "CRICSHEET", null, "lords-w2-" + tag + "-" + i, null, true, null, now, now
            ));
        }
        matchRepository.saveAllAndFlush(extraWins);
        jdbcTemplate.update("UPDATE matches SET venue_id = ? WHERE cricsheet_match_id LIKE ?", lordsId, "lords-w2-" + tag + "-%");

        mockMvc.perform(get("/api/historical/venues/{venueKey}/analytics", lordsId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.decidedMatches").value(15))
                .andExpect(jsonPath("$.venueCharacterLabel").value("Batting-first leaning"));
    }
}
