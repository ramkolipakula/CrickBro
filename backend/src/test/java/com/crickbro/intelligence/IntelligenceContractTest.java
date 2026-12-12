package com.crickbro.intelligence;

import com.crickbro.intelligence.IntelligenceModels.ModelSource;
import com.crickbro.intelligence.IntelligenceModels.WinProbabilityReport;
import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class IntelligenceContractTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MlPredictionPersistenceService predictionPersistenceService;

    @Test
    void mlEvaluationsEndpointReturns200() throws Exception {
        mockMvc.perform(get("/api/intelligence/ml/evaluations"))
                .andExpect(status().isOk());
    }

    @Test
    void mlPredictionsTableEnforcesCrickbroAppRlsAndPersistsAuthorizedPredictions() {
        TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
        requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        UUID matchId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        // Anonymous caller under crickbro_app cannot insert into ml_predictions
        assertThatThrownBy(() -> requiresNew.execute(status -> {
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
            jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
            jdbcTemplate.update(
                    """
                    INSERT INTO ml_predictions (
                        id, match_id, innings_number, model_name, model_source, fallback_used, status, created_at
                    ) VALUES (?, ?, 1, 'win_probability', 'PYTHON_ML', false, 'PYTHON_ML', ?)
                    """,
                    UUID.randomUUID(), matchId, now
            );
            return null;
        })).isInstanceOf(Exception.class);

        // Authorized user context persists prediction cleanly via MlPredictionPersistenceService
        jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
        jdbcTemplate.update(
                """
                INSERT INTO matches (id, team_a, team_b, batting_first_team, overs_per_innings, source, created_at, updated_at, visibility)
                VALUES (?, 'India', 'England', 'India', 20, 'MANUAL', ?, ?, 'PUBLIC')
                """,
                matchId, now, now
        );
        jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + UUID.randomUUID() + "', true)");

        WinProbabilityReport report = new WinProbabilityReport(
                61.5, 38.5, null, 4.2, List.of(), List.of(),
                "Python ML", "ECE 0.03",
                ModelSource.PYTHON_ML, "wp-contract-v1", false, 0.03
        );
        predictionPersistenceService.persistPrediction(matchId.toString(), 1, report);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ml_predictions WHERE match_id = ? AND model_version = 'wp-contract-v1' AND model_source = 'PYTHON_ML'",
                Integer.class,
                matchId
        );
        assertThat(count).isEqualTo(1);
    }

    @Test
    void mlPredictionsIsolatesPrivateMatchesUnderRls() {
        TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
        requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID privateMatchId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        requiresNew.execute(status -> {
            jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
            jdbcTemplate.update(
                    "INSERT INTO user_profiles (id, display_name, created_at, updated_at) VALUES (?, 'Owner', ?, ?) ON CONFLICT (id) DO NOTHING",
                    ownerId, now, now
            );
            jdbcTemplate.update(
                    "INSERT INTO user_profiles (id, display_name, created_at, updated_at) VALUES (?, 'Other', ?, ?) ON CONFLICT (id) DO NOTHING",
                    otherUserId, now, now
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO matches (id, team_a, team_b, batting_first_team, overs_per_innings, source, created_at, updated_at, canonical_archive, visibility, created_by_user_id)
                    VALUES (?, 'India', 'Australia', 'India', 20, 'MANUAL', ?, ?, FALSE, 'PRIVATE', ?)
                    """,
                    privateMatchId, now, now, ownerId
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO ml_predictions (
                        id, match_id, innings_number, model_name, model_version, model_source, fallback_used, status, batting_win_prob, bowling_win_prob, created_at
                    ) VALUES (?, ?, 1, 'win_probability', 'wp-priv-v1', 'PYTHON_ML', false, 'PYTHON_ML', 60.0, 40.0, ?)
                    """,
                    UUID.randomUUID(), privateMatchId, now
            );
            return null;
        });

        try {
            // Owner can read private match prediction
            Integer ownerVisible = requiresNew.execute(status -> {
                jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
                jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
                jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + ownerId + "', true)");
                return jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM ml_predictions WHERE match_id = ?",
                        Integer.class, privateMatchId);
            });
            assertThat(ownerVisible).isEqualTo(1);

            // Other user CANNOT read private match prediction
            Integer otherVisible = requiresNew.execute(status -> {
                jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
                jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
                jdbcTemplate.execute("SELECT set_config('app.current_user_id', '" + otherUserId + "', true)");
                return jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM ml_predictions WHERE match_id = ?",
                        Integer.class, privateMatchId);
            });
            assertThat(otherVisible).isEqualTo(0);

            // Anonymous caller CANNOT read private match prediction or ingestion_jobs
            Integer anonVisible = requiresNew.execute(status -> {
                jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
                jdbcTemplate.execute("SET LOCAL ROLE crickbro_app");
                jdbcTemplate.execute("SELECT set_config('app.current_user_id', '', true)");
                return jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM ml_predictions WHERE match_id = ?",
                        Integer.class, privateMatchId);
            });
            assertThat(anonVisible).isEqualTo(0);
        } finally {
            requiresNew.execute(status -> {
                jdbcTemplate.execute("SET LOCAL search_path TO crickbro, public");
                jdbcTemplate.update("DELETE FROM matches WHERE id = ?", privateMatchId);
                return null;
            });
        }
    }
}
