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
    void rejectsUnsupportedMatchType() {
        String unsupportedJson = """
                {
                  "info": {
                    "match_type": "HUNDRED",
                    "overs": 16,
                    "teams": ["Oval Invincibles", "Southern Brave"]
                  },
                  "innings": [{ "team": "Oval Invincibles", "overs": [] }]
                }
                """;
        assertThatThrownBy(() -> parser.parse(unsupportedJson, UUID.randomUUID()))
                .isInstanceOf(UnsupportedCricketRuleException.class)
                .hasMessageContaining("Unsupported match_type");
    }

    @Test
    void parsesOdiAndTestMatchesWithRegistryDeclarationFollowOnAndOutcome() {
        String odiJson = """
                {
                  "info": {
                    "match_type": "ODI",
                    "overs": 50,
                    "season": "2023",
                    "event": { "name": "ICC Cricket World Cup", "match_number": 48 },
                    "dates": ["2023-11-19"],
                    "teams": ["India", "Australia"],
                    "venue": "Narendra Modi Stadium, Ahmedabad",
                    "registry": {
                      "people": {
                        "V Kohli": "ba607b88",
                        "JJ Bumrah": "462411b3"
                      }
                    },
                    "outcome": { "winner": "Australia", "by": { "wickets": 6 } }
                  },
                  "innings": [
                    {
                      "team": "India",
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "V Kohli", "non_striker": "R Sharma", "bowler": "MA Starc", "runs": { "batter": 4, "extras": 0, "total": 4 } }
                        ]
                      }]
                    },
                    {
                      "team": "Australia",
                      "target": { "overs": 50, "runs": 241 },
                      "overs": [{
                        "over": 0,
                        "deliveries": [
                          { "batter": "TM Head", "non_striker": "DA Warner", "bowler": "JJ Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } }
                        ]
                      }]
                    }
                  ]
                }
                """;
        var odi = parser.parse(odiJson, UUID.randomUUID());
        assertThat(odi.format()).isEqualTo(com.crickbro.cricketdata.MatchFormat.ODI);
        assertThat(odi.oversPerInnings()).isEqualTo(50);
        assertThat(odi.competition()).isEqualTo("ICC Cricket World Cup");
        assertThat(odi.season()).isEqualTo("2023");
        assertThat(odi.registryPeople()).containsEntry("V Kohli", "ba607b88");
        assertThat(odi.winnerTeam()).isEqualTo("Australia");

        String testJson = """
                {
                  "info": {
                    "match_type": "Test",
                    "dates": ["2024-12-26"],
                    "teams": ["Australia", "India"],
                    "venue": "Melbourne Cricket Ground",
                    "event": { "name": "Border-Gavaskar Trophy" },
                    "outcome": { "result": "draw" }
                  },
                  "innings": [
                    { "team": "Australia", "declared": true, "overs": [{ "over": 0, "deliveries": [{ "batter": "S Konstas", "non_striker": "UT Khawaja", "bowler": "JJ Bumrah", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }] },
                    { "team": "India", "overs": [{ "over": 0, "deliveries": [{ "batter": "YBK Jaiswal", "non_striker": "KL Rahul", "bowler": "PJ Cummins", "runs": { "batter": 0, "extras": 0, "total": 0 } }] }] },
                    { "team": "India", "overs": [{ "over": 0, "deliveries": [{ "batter": "YBK Jaiswal", "non_striker": "KL Rahul", "bowler": "MA Starc", "runs": { "batter": 2, "extras": 0, "total": 2 } }] }] }
                  ]
                }
                """;
        var testParsed = parser.parse(testJson, UUID.randomUUID());
        assertThat(testParsed.format()).isEqualTo(com.crickbro.cricketdata.MatchFormat.TEST);
        assertThat(testParsed.oversPerInnings()).isNull();
        assertThat(testParsed.inningsMetadata().get(0).declared()).isTrue();
        assertThat(testParsed.inningsMetadata().get(2).followOn()).isTrue();
        assertThat(testParsed.outcomeType()).isEqualTo(com.crickbro.domain.MatchOutcomeType.DRAW);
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
                        "wickets": [{ "kind": "unknown dismissal kind", "player_out": "A" }]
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
