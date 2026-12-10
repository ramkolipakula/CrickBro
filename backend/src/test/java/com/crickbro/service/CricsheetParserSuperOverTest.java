package com.crickbro.service;

import com.crickbro.service.CricsheetParser.ParsedCricsheetMatch;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CricsheetParserSuperOverTest {

    private final CricsheetParser parser = new CricsheetParser(new ObjectMapper());

    @Test
    void parsesMultipleSuperOverRoundsWithoutBreakingRegulationInnings() {
        String json = """
                {
                  "meta": { "data_version": "1.1.0" },
                  "info": {
                    "match_type": "T20",
                    "overs": 20,
                    "teams": ["Mumbai Indians", "Kings XI Punjab"],
                    "dates": ["2020-10-18"],
                    "venue": "Dubai International Cricket Stadium",
                    "event": { "name": "Indian Premier League", "match_number": 36 },
                    "season": "2020/21",
                    "outcome": { "winner": "Kings XI Punjab", "eliminator": "Kings XI Punjab" }
                  },
                  "innings": [
                    {
                      "team": "Mumbai Indians",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "R Sharma", "non_striker": "Q de Kock", "bowler": "M Shami", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    },
                    {
                      "team": "Kings XI Punjab",
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "KL Rahul", "non_striker": "M Agarwal", "bowler": "J Bumrah", "runs": { "batter": 1, "extras": 0, "total": 1 } }] }]
                    },
                    {
                      "team": "Kings XI Punjab",
                      "super_over": true,
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "KL Rahul", "non_striker": "N Pooran", "bowler": "J Bumrah", "runs": { "batter": 2, "extras": 0, "total": 2 } }] }]
                    },
                    {
                      "team": "Mumbai Indians",
                      "super_over": true,
                      "target": { "runs": 6 },
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "R Sharma", "non_striker": "Q de Kock", "bowler": "M Shami", "runs": { "batter": 2, "extras": 0, "total": 2 } }] }]
                    },
                    {
                      "team": "Mumbai Indians",
                      "super_over": true,
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "K Pollard", "non_striker": "H Pandya", "bowler": "C Jordan", "runs": { "batter": 4, "extras": 0, "total": 4 } }] }]
                    },
                    {
                      "team": "Kings XI Punjab",
                      "super_over": true,
                      "target": { "runs": 12 },
                      "overs": [{ "over": 0, "deliveries": [{ "batter": "C Gayle", "non_striker": "M Agarwal", "bowler": "T Boult", "runs": { "batter": 6, "extras": 0, "total": 6 } }] }]
                    }
                  ]
                }
                """;

        ParsedCricsheetMatch parsed = parser.parse(json, UUID.randomUUID());

        // Regulation innings untouched
        assertThat(parsed.inningsMetadata()).hasSize(2);
        assertThat(parsed.events()).hasSize(2);
        assertThat(parsed.inningsMetadata()).allMatch(m -> !m.isSuperOver() && m.superOverRound() == 0);

        // Two Super Over rounds (4 innings total)
        assertThat(parsed.superOverInningsMetadata()).hasSize(4);
        assertThat(parsed.superOverInningsMetadata().get(0).superOverRound()).isEqualTo(1);
        assertThat(parsed.superOverInningsMetadata().get(1).superOverRound()).isEqualTo(1);
        assertThat(parsed.superOverInningsMetadata().get(2).superOverRound()).isEqualTo(2);
        assertThat(parsed.superOverInningsMetadata().get(3).superOverRound()).isEqualTo(2);
        assertThat(parsed.superOverInningsMetadata()).allMatch(CricsheetParser.ParsedInningsMeta::isSuperOver);

        assertThat(parsed.superOverEvents()).hasSize(4);
    }
}
