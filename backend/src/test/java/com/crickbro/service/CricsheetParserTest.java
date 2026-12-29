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
    void parsesAuthenticTieEliminatorAndBowlOutAndMetadataAndCanonicalHash() {
        String compact = "{\"meta\":{\"data_version\":\"1.1.0\",\"created\":\"2020-10-18\",\"revision\":2},\"info\":{\"balls_per_over\":6,\"gender\":\"male\",\"team_type\":\"club\",\"match_type\":\"T20\",\"overs\":20,\"teams\":[\"Mumbai Indians\",\"Kings XI Punjab\"],\"event\":{\"name\":\"Indian Premier League\",\"match_number\":36},\"outcome\":{\"result\":\"tie\",\"eliminator\":\"Kings XI Punjab\"}},\"innings\":[{\"team\":\"Mumbai Indians\",\"overs\":[{\"over\":0,\"deliveries\":[{\"batter\":\"R Sharma\",\"non_striker\":\"Q de Kock\",\"bowler\":\"M Shami\",\"runs\":{\"batter\":1,\"extras\":0,\"total\":1},\"wickets\":[{\"kind\":\"retired hurt\",\"player_out\":\"R Sharma\"}]}]}]},{\"team\":\"Kings XI Punjab\",\"overs\":[{\"over\":0,\"deliveries\":[{\"batter\":\"KL Rahul\",\"non_striker\":\"M Agarwal\",\"bowler\":\"J Bumrah\",\"runs\":{\"batter\":1,\"extras\":0,\"total\":1}}]}]}]}";
        String reformatted = "\uFEFF{\r\n"
                + "  \"innings\": [\r\n"
                + "    {\r\n"
                + "      \"overs\": [ { \"deliveries\": [ { \"wickets\": [ { \"player_out\": \"R Sharma\", \"kind\": \"retired hurt\" } ], \"runs\": { \"total\": 1, \"extras\": 0, \"batter\": 1 }, \"bowler\": \"M Shami\", \"non_striker\": \"Q de Kock\", \"batter\": \"R Sharma\" } ], \"over\": 0 } ],\r\n"
                + "      \"team\": \"Mumbai Indians\"\r\n"
                + "    },\r\n"
                + "    {\r\n"
                + "      \"overs\": [ { \"deliveries\": [ { \"runs\": { \"total\": 1, \"extras\": 0, \"batter\": 1 }, \"bowler\": \"J Bumrah\", \"non_striker\": \"M Agarwal\", \"batter\": \"KL Rahul\" } ], \"over\": 0 } ],\r\n"
                + "      \"team\": \"Kings XI Punjab\"\r\n"
                + "    }\r\n"
                + "  ],\r\n"
                + "  \"info\": {\r\n"
                + "    \"outcome\": { \"eliminator\": \"Kings XI Punjab\", \"result\": \"tie\" },\r\n"
                + "    \"event\": { \"match_number\": 36, \"name\": \"Indian Premier League\" },\r\n"
                + "    \"teams\": [\"Mumbai Indians\", \"Kings XI Punjab\"],\r\n"
                + "    \"overs\": 20,\r\n"
                + "    \"match_type\": \"T20\",\r\n"
                + "    \"team_type\": \"club\",\r\n"
                + "    \"gender\": \"male\",\r\n"
                + "    \"balls_per_over\": 6\r\n"
                + "  },\r\n"
                + "  \"meta\": { \"revision\": 2, \"created\": \"2020-10-18\", \"data_version\": \"1.1.0\" }\r\n"
                + "}\r\n";

        var p1 = parser.parse(compact, UUID.randomUUID());
        var p2 = parser.parse(reformatted, UUID.randomUUID());
        assertThat(p1.payloadSha256()).isEqualTo(p2.payloadSha256());
        assertThat(CricsheetParser.computeSha256(compact)).isEqualTo(CricsheetParser.computeSha256(reformatted));
        assertThat(p1.outcomeType()).isEqualTo(com.crickbro.domain.MatchOutcomeType.TIE);
        assertThat(p1.winnerTeam()).isNull();
        assertThat(p1.metadata().tieBreakerWinner()).isEqualTo("Kings XI Punjab");
        assertThat(p1.resultSummary()).contains("Kings XI Punjab");
        assertThat(p1.metadata().gender()).isEqualTo("male");
        assertThat(p1.metadata().teamType()).isEqualTo("club");
        assertThat(p1.metadata().dataVersion()).isEqualTo("1.1.0");
        assertThat(p1.metadata().revision()).isEqualTo(2);
        // Raw innings summary excludes RETIRED_HURT from teamWickets while keeping allDismissals == 1
        assertThat(p1.rawInningsSummaries().get(1).teamWickets()).isZero();
        assertThat(p1.rawInningsSummaries().get(1).allDismissals()).isEqualTo(1);
        // No fabricated 1970 (Instant.EPOCH) timestamp when info.dates is omitted
        assertThat(p1.events().get(0).eventTimestamp()).isNull();

        // Canonical identity normalization strips folder path & .json; numeric stems set cricsheetMatchId
        var numId1 = CricsheetParser.normalizeMatchIdentity("1082591.json", p1.payloadSha256());
        var numId2 = CricsheetParser.normalizeMatchIdentity("ipl_json/chunk_01/1082591.json", p1.payloadSha256());
        assertThat(numId1.externalMatchId()).isEqualTo("1082591");
        assertThat(numId1.cricsheetMatchId()).isEqualTo("1082591");
        assertThat(numId2).isEqualTo(numId1);

        var namedId = CricsheetParser.normalizeMatchIdentity("dir/custom-match.json", p1.payloadSha256());
        assertThat(namedId.externalMatchId()).isEqualTo("custom-match");
        assertThat(namedId.cricsheetMatchId()).isNull();
        assertThat(namedId.numericPrefixCandidate()).isNull();

        // Renamed non-numeric stem wrapping numeric ID exposes numericPrefixCandidate
        var renamedNum = CricsheetParser.normalizeMatchIdentity("dir/1082591_v2.json", p1.payloadSha256());
        assertThat(renamedNum.externalMatchId()).isEqualTo("1082591_v2");
        assertThat(renamedNum.cricsheetMatchId()).isNull();
        assertThat(renamedNum.numericPrefixCandidate()).isEqualTo("1082591");

        // Blank or oversized canonical IDs reject instead of inventing or truncating IDs
        assertThatThrownBy(() -> CricsheetParser.normalizeMatchIdentity("   ", p1.payloadSha256()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ambiguous");
        assertThatThrownBy(() -> CricsheetParser.normalizeMatchIdentity("a".repeat(125) + ".json", p1.payloadSha256()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("truncation");

        // bowl_out tiebreaker
        String bowlOutJson = compact.replace("\"eliminator\":\"Kings XI Punjab\"", "\"bowl_out\":\"India\"");
        var boParsed = parser.parse(bowlOutJson, UUID.randomUUID());
        assertThat(boParsed.outcomeType()).isEqualTo(com.crickbro.domain.MatchOutcomeType.TIE);
        assertThat(boParsed.metadata().tieBreakerWinner()).isEqualTo("India");
        assertThat(boParsed.metadata().tieBreakerMethod()).isEqualTo("BOWL_OUT");
        assertThat(boParsed.resultSummary()).contains("India");
    }

    @Test
    void parsesTargetOversInvalidDateMissingFieldsReplacementsNonBoundaryAndLegacyEliminator() {
        String json = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "balls_per_over": 6,
                    "gender": "male",
                    "team_type": "club",
                    "dates": ["2025-13-45"],
                    "missing": { "powerplays": true, "match_number": true },
                    "event": { "name": "Indian Premier League" },
                    "teams": ["Alpha", "Beta"],
                    "outcome": { "winner": "Beta", "eliminator": "Beta" }
                  },
                  "innings": [
                    {
                      "team": "Alpha",
                      "overs": [{
                        "over": 0,
                        "deliveries": [{
                          "batter": "A1", "non_striker": "A2", "bowler": "B1",
                          "runs": { "batter": 4, "extras": 0, "total": 4, "non_boundary": true },
                          "replacements": { "role": [{ "in": "A3", "out": "A1", "reason": "impact", "role": "batter" }] }
                        }]
                      }]
                    },
                    {
                      "team": "Beta",
                      "target": { "overs": 15.4, "runs": 120 },
                      "overs": []
                    }
                  ]
                }
                """;
        var parsed = parser.parse(json, UUID.randomUUID());
        assertThat(parsed.matchDate()).isNull();
        assertThat(parsed.metadata().invalidDateFlagged()).isTrue();
        assertThat(parsed.events().get(0).eventTimestamp()).isNull();
        assertThat(parsed.metadata().missingDataFlagged()).isTrue();
        assertThat(parsed.metadata().missingFields()).containsExactly("match_number", "powerplays");
        assertThat(parsed.rawInningsSummaries().get(1).hasReplacements()).isTrue();
        assertThat(parsed.rawInningsSummaries().get(1).replacementCount()).isEqualTo(1);
        assertThat(parsed.rawInningsSummaries().get(1).hasNonBoundaryRuns()).isTrue();
        assertThat(parsed.rawInningsSummaries().get(1).nonBoundaryCount()).isEqualTo(1);
        assertThat(parsed.inningsMetadata().get(1).targetOvers()).isEqualTo(15.4);
        // Legacy winner + eliminator without result:"tie" normalizes consistently to TIE
        assertThat(parsed.outcomeType()).isEqualTo(com.crickbro.domain.MatchOutcomeType.TIE);
        assertThat(parsed.winnerTeam()).isNull();
        assertThat(parsed.metadata().tieBreakerWinner()).isEqualTo("Beta");
        assertThat(parsed.metadata().tieBreakerMethod()).isEqualTo("ELIMINATOR");
    }

    @Test
    void rejectsNonAlternatingSuperOverTeamsInSameRound() {
        String badSo = """
                {
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "gender": "male",
                    "team_type": "international",
                    "teams": ["India", "Australia"],
                    "outcome": { "result": "tie", "eliminator": "India" }
                  },
                  "innings": [
                    { "team": "India", "overs": [] },
                    { "team": "Australia", "overs": [] },
                    { "team": "India", "super_over": true, "overs": [] },
                    { "team": "India", "super_over": true, "overs": [] }
                  ]
                }
                """;
        assertThatThrownBy(() -> parser.parse(badSo, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("same team");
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

    @Test
    void flagsInvalidSecondaryDateAndRejectsConflictingEliminatorAndBowlOut() {
        String badSecondDateJson = """
                {
                  "info": {
                    "match_type": "T20",
                    "team_type": "club",
                    "gender": "male",
                    "overs": 1,
                    "teams": ["Alpha", "Beta"],
                    "dates": ["2025-04-01", "not-a-date"],
                    "outcome": { "result": "no result" }
                  },
                  "innings": [{ "team": "Alpha", "overs": [] }]
                }
                """;
        CricsheetParser.ParsedCricsheetMatch parsedBadDate = parser.parse(badSecondDateJson, UUID.randomUUID());
        assertThat(parsedBadDate.matchDate()).isEqualTo(java.time.LocalDate.of(2025, 4, 1));
        assertThat(parsedBadDate.metadata().invalidDateFlagged()).isTrue();

        String conflictingTbJson = """
                {
                  "info": {
                    "match_type": "T20",
                    "team_type": "club",
                    "gender": "male",
                    "overs": 1,
                    "teams": ["Alpha", "Beta"],
                    "dates": ["2025-04-01"],
                    "outcome": { "result": "tie", "eliminator": "Alpha", "bowl_out": "Beta" }
                  },
                  "innings": [{ "team": "Alpha", "overs": [] }]
                }
                """;
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> parser.parse(conflictingTbJson, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Conflicting outcome.eliminator");
    }
}
