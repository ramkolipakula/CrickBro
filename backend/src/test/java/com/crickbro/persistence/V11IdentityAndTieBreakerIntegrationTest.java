package com.crickbro.persistence;

import com.crickbro.service.CricsheetParser;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class V11IdentityAndTieBreakerIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private void insertMatchIsolated(
            String source,
            String externalId,
            String cricsheetId,
            boolean canonical,
            String outcomeType,
            String winnerTeam,
            String tieMethod,
            String tieWinner
    ) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.executeWithoutResult(status -> insertMatch(
                source, externalId, cricsheetId, canonical, outcomeType, winnerTeam, tieMethod, tieWinner
        ));
    }

    private void insertMatch(
            String source,
            String externalId,
            String cricsheetId,
            boolean canonical,
            String outcomeType,
            String winnerTeam,
            String tieMethod,
            String tieWinner
    ) {
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update(
                """
                INSERT INTO matches (
                    id, team_a, team_b, batting_first_team, overs_per_innings, format,
                    outcome_type, winner_team, tie_breaker_method, tie_breaker_winner,
                    source, external_match_id, cricsheet_match_id, canonical_archive,
                    visibility, created_at, updated_at
                )
                VALUES (?, 'India', 'Australia', 'India', 20, 'T20', ?, ?, ?, ?, ?, ?, ?, ?, 'PUBLIC', ?, ?)
                """,
                UUID.randomUUID(), outcomeType, winnerTeam, tieMethod, tieWinner,
                source, externalId, cricsheetId, canonical, now, now
        );
    }

    @Test
    void parserCanonicalIdentityMatchesM4DecisionTable() {
        assertThat(CricsheetParser.normalizeMatchIdentity("1082591.json", "s").cricsheetMatchId()).isEqualTo("1082591");
        assertThat(CricsheetParser.normalizeMatchIdentity("1082591_v2.json", "s").numericPrefixCandidate()).isEqualTo("1082591");
        assertThat(CricsheetParser.normalizeMatchIdentity("1082591_REV3.json", "s").numericPrefixCandidate()).isEqualTo("1082591");
        assertThat(CricsheetParser.normalizeMatchIdentity("2024-match-a.json", "s").numericPrefixCandidate()).isNull();
        assertThat(CricsheetParser.normalizeMatchIdentity("2024-match-b.json", "s").numericPrefixCandidate()).isNull();
        assertThat(CricsheetParser.normalizeMatchIdentity("2024_v2.json", "s").numericPrefixCandidate()).isNull();
        assertThat(CricsheetParser.normalizeMatchIdentity("1082591-a.json", "s").numericPrefixCandidate()).isNull();
        assertThat(CricsheetParser.normalizeMatchIdentity("1082591.bak.json", "s").numericPrefixCandidate()).isNull();
        assertThat(CricsheetParser.normalizeMatchIdentity("123.json", "s").cricsheetMatchId()).isEqualTo("123");
        assertThatThrownBy(() -> CricsheetParser.normalizeMatchIdentity("00123.json", "s"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("leading-zero");
        assertThatThrownBy(() -> CricsheetParser.normalizeMatchIdentity("   .json", "s"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void v11EnforcesCanonicalMatchKeyUniquenessAcrossOutOfBandSqlAndPreservesDistinctIds() {
        String tag = "v11-" + UUID.randomUUID().toString().substring(0, 8);
        String baseNum = String.valueOf(700_000_000L + Math.floorMod(System.nanoTime(), 99_000_000L));
        try {
            // 1. Base canonical numeric ID
            insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum, baseNum, true, "WIN", "India", null, null);
            String computed = jdbcTemplate.queryForObject(
                    "SELECT canonical_match_key FROM matches WHERE source = 'CRICSHEET_ARCHIVE' AND external_match_id = ?",
                    String.class, baseNum
            );
            assertThat(computed).isEqualTo(baseNum);

            // 2. Suffix revisions (_v2, _v3, _REV2) collide on GENERATED canonical_match_key
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum + "_v2", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum + "_v3", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum + "_REV2", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);

            // 3. 10x numeric ID and ambiguous hyphen/dot/4-digit-year IDs remain DISTINCT
            insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum + "0", baseNum + "0", true, "WIN", "India", null, null);
            insertMatchIsolated("CRICSHEET_ARCHIVE", "2024-match-a-" + tag, null, true, "WIN", "India", null, null);
            insertMatchIsolated("CRICSHEET_ARCHIVE", "2024-match-b-" + tag, null, true, "WIN", "India", null, null);
            insertMatchIsolated("CRICSHEET_ARCHIVE", "2024_v2_" + tag, null, true, "WIN", "India", null, null);
            insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum + "-a", null, true, "WIN", "India", null, null);
            insertMatchIsolated("CRICSHEET_ARCHIVE", baseNum + ".bak", null, true, "WIN", "India", null, null);

            // 4. Case-insensitive uniqueness (ABC123 vs abc123)
            String upper = "ABC123-" + tag.toUpperCase();
            insertMatchIsolated("CRICSHEET_ARCHIVE", upper, null, true, "WIN", "India", null, null);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", upper.toLowerCase(), null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);

            // 5. Cross-source MANUAL isolation
            insertMatchIsolated("MANUAL", baseNum, null, false, "IN_PROGRESS", null, null, null);

            // 6. Reject leading zeros, blank, whitespace-only, untrimmed IDs
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", "00123", "00123", true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", "00123", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", "", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", "   ", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", " " + baseNum + "9 ", null, true, "WIN", "India", null, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbcTemplate.update(
                    "DELETE FROM matches WHERE external_match_id LIKE ? OR external_match_id LIKE ?",
                    baseNum + "%", "%" + tag + "%"
            );
            jdbcTemplate.update(
                    "DELETE FROM matches WHERE LOWER(external_match_id) = LOWER(?)",
                    "ABC123-" + tag.toUpperCase()
            );
        }
    }

    @Test
    void v11SupportsModernLegacyAndOrdinaryTieStatesAndKeepsCoverageJsonText() {
        String pfx = String.valueOf(800_000_000L + Math.floorMod(System.nanoTime(), 99_000_000L));
        try {
            // Modern structured ELIMINATOR and BOWL_OUT ties
            insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "1", pfx + "1", true, "TIE", null, "ELIMINATOR", "India");
            insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "2", pfx + "2", true, "TIE", null, "BOWL_OUT", "Australia");
            // Legacy winner-only TIE (Decision 4)
            insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "3", pfx + "3", true, "TIE", null, null, "India");
            // Ordinary tie with no tie-breaker
            insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "4", pfx + "4", true, "TIE", null, null, null);

            // Invalid combinations rejected
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "5", pfx + "5", true, "TIE", null, "ELIMINATOR", null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "6", pfx + "6", true, "WIN", "India", "ELIMINATOR", "India"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "7", pfx + "7", true, "TIE", null, "ELIMINATOR", "England"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> insertMatchIsolated("CRICSHEET_ARCHIVE", pfx + "8", pfx + "8", true, "TIE", null, "COIN_TOSS", "India"))
                    .isInstanceOf(DataIntegrityViolationException.class);

            // dataset_versions.coverage_json MUST stay TEXT in V11
            String colType = jdbcTemplate.queryForObject(
                    "SELECT data_type FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'dataset_versions' AND column_name = 'coverage_json'",
                    String.class
            );
            assertThat(colType).isEqualToIgnoringCase("text");
        } finally {
            jdbcTemplate.update("DELETE FROM matches WHERE external_match_id LIKE ?", pfx + "%");
        }
    }
}
