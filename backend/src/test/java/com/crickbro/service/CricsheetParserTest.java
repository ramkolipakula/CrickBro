package com.crickbro.service;

import com.crickbro.domain.ExtraType;
import com.crickbro.domain.MatchEngine;
import com.crickbro.domain.MatchState;
import com.crickbro.domain.MatchStatus;
import com.crickbro.domain.UnsupportedCricketRuleException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CricsheetParserTest {

    private final CricsheetParser parser = new CricsheetParser(new ObjectMapper());
    private final MatchEngine engine = new MatchEngine();

    @Test
    void rejectsNonT20Match() {
        String odiJson = """
                {
                  "info": {
                    "match_type": "ODI",
                    "overs": 50,
                    "teams": ["India", "Australia"]
                  },
                  "innings": [{ "team": "India", "overs": [] }]
                }
                """;
        assertThatThrownBy(() -> parser.parse(odiJson, UUID.randomUUID()))
                .isInstanceOf(UnsupportedCricketRuleException.class)
                .hasMessageContaining("Only T20/IT20");
    }

    @Test
    void rejectsUnsupportedDismissalType() {
        String unsupportedWicketJson = """
                {
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["India", "Australia"]
                  },
                  "innings": [{
                    "team": "India",
                    "overs": [{
                      "over": 0,
                      "deliveries": [{
                        "batter": "A",
                        "non_striker": "B",
                        "bowler": "C",
                        "runs": { "batter": 0, "extras": 0, "total": 0 },
                        "wickets": [{ "kind": "obstructing the field", "player_out": "A" }]
                      }]
                    }]
                  }]
                }
                """;
        assertThatThrownBy(() -> parser.parse(unsupportedWicketJson, UUID.randomUUID()))
                .isInstanceOf(UnsupportedCricketRuleException.class)
                .hasMessageContaining("Unsupported dismissal type");
    }

    @Test
    void rejectsMalformedJsonAndMismatchedExtrasOrRuns() {
        assertThatThrownBy(() -> parser.parse("{not-valid-json", UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);

        String badTotalJson = """
                {
                  "info": { "match_type": "T20", "overs": 20, "teams": ["India", "Australia"] },
                  "innings": [{
                    "team": "India",
                    "overs": [{
                      "over": 0,
                      "deliveries": [{
                        "batter": "A", "non_striker": "B", "bowler": "C",
                        "runs": { "batter": 4, "extras": 0, "total": 6 }
                      }]
                    }]
                  }]
                }
                """;
        assertThatThrownBy(() -> parser.parse(badTotalJson, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("runs.total");

        String mixedWideLegByeJson = """
                {
                  "info": { "match_type": "T20", "overs": 20, "teams": ["India", "Australia"] },
                  "innings": [{
                    "team": "India",
                    "overs": [{
                      "over": 0,
                      "deliveries": [{
                        "batter": "A", "non_striker": "B", "bowler": "C",
                        "extras": { "wides": 1, "legbyes": 1 },
                        "runs": { "batter": 0, "extras": 2, "total": 2 }
                      }]
                    }]
                  }]
                }
                """;
        assertThatThrownBy(() -> parser.parse(mixedWideLegByeJson, UUID.randomUUID()))
                .isInstanceOf(UnsupportedCricketRuleException.class);
    }

    @Test
    void parsesTiedIt20MatchSkippingSuperOverAndSupportingNoBallPlusLegByes() {
        String tiedIt20Json = """
                {
                  "info": {
                    "match_type": "IT20",
                    "overs": 1,
                    "teams": ["New Zealand", "England"],
                    "dates": ["2019-11-10"]
                  },
                  "innings": [
                    {
                      "team": "New Zealand",
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "Guptill", "non_striker": "Munro", "bowler": "Jordan", "extras": { "noballs": 1, "legbyes": 1 }, "runs": { "batter": 0, "extras": 2, "total": 2 } },
                          { "batter": "Munro", "non_striker": "Guptill", "bowler": "Jordan", "runs": { "batter": 6, "extras": 0, "total": 6 } },
                          { "batter": "Munro", "non_striker": "Guptill", "bowler": "Jordan", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Munro", "non_striker": "Guptill", "bowler": "Jordan", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Munro", "non_striker": "Guptill", "bowler": "Jordan", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Munro", "non_striker": "Guptill", "bowler": "Jordan", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Munro", "non_striker": "Guptill", "bowler": "Jordan", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]
                      }]
                    },
                    {
                      "team": "England",
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "Bairstow", "non_striker": "Malan", "bowler": "Boult", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                          { "batter": "Bairstow", "non_striker": "Malan", "bowler": "Boult", "runs": { "batter": 4, "extras": 0, "total": 4 } },
                          { "batter": "Bairstow", "non_striker": "Malan", "bowler": "Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Bairstow", "non_striker": "Malan", "bowler": "Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Bairstow", "non_striker": "Malan", "bowler": "Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } },
                          { "batter": "Bairstow", "non_striker": "Malan", "bowler": "Boult", "runs": { "batter": 0, "extras": 0, "total": 0 } }
                        ]
                      }]
                    },
                    {
                      "team": "England",
                      "super_over": true,
                      "overs": []
                    }
                  ]
                }
                """;

        UUID matchId = UUID.randomUUID();
        CricsheetParser.ParsedCricsheetMatch parsed = parser.parse(tiedIt20Json, matchId);
        assertThat(parsed.events()).hasSize(13);
        assertThat(parsed.events().get(0).extraType()).isEqualTo(ExtraType.NO_BALL);

        MatchState finalState = engine.replay(
                MatchState.initial(matchId, parsed.teamA(), parsed.teamB(), parsed.battingFirstTeam(), parsed.oversPerInnings()),
                parsed.events());

        assertThat(finalState.status()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(finalState.innings1().totalRuns()).isEqualTo(8);
        assertThat(finalState.innings2().totalRuns()).isEqualTo(8);
        assertThat(finalState.winnerTeam()).isNull();
        assertThat(finalState.resultSummary()).isEqualTo("Match tied");
    }
}
