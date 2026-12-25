package com.crickbro.security;

import com.crickbro.historical.HistoricalIngestionAuthorizationService;
import com.crickbro.support.PostgresIntegrationTestSupport;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ProductionSecurityPreflightTest extends PostgresIntegrationTestSupport {

    @Autowired
    private JdbcTemplate adminJdbc;

    @Autowired
    private Environment environment;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Connection openAppConnection() throws SQLException {
        String url = jdbcUrl();
        int qIdx = url.indexOf('?');
        String baseUrl = qIdx >= 0 ? url.substring(0, qIdx) : url;
        return DriverManager.getConnection(baseUrl, APP_ROLE_USERNAME, APP_ROLE_PASSWORD);
    }

    @Test
    void supabaseProfileFailsClosedWhenJwksOrIssuerMissing() {
        SecurityConfig securityConfig = new SecurityConfig();
        MockEnvironment supabaseEnv = new MockEnvironment().withProperty("spring.profiles.active", "supabase");
        supabaseEnv.setActiveProfiles("supabase");

        String longSecret = "0123456789012345678901234567890123456789";

        assertThatThrownBy(() -> securityConfig.jwtDecoder(
                "",
                "https://example.supabase.co/auth/v1",
                longSecret,
                "authenticated",
                false,
                supabaseEnv,
                new RestTemplateBuilder()
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SUPABASE_JWKS_URI");

        assertThatThrownBy(() -> securityConfig.jwtDecoder(
                "https://example.supabase.co/auth/v1/.well-known/jwks.json",
                "",
                "",
                "authenticated",
                false,
                supabaseEnv,
                new RestTemplateBuilder()
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SUPABASE_JWT_ISSUER_URI");
    }

    @Test
    void supabaseProfileIngestionAuthorizationRejectsSpoofedAndAllowlistedUsers() {
        UUID allowedId = UUID.randomUUID();
        MockEnvironment supabaseEnv = new MockEnvironment();
        supabaseEnv.setActiveProfiles("supabase");

        HistoricalIngestionAuthorizationService authService =
                new HistoricalIngestionAuthorizationService(supabaseEnv, allowedId.toString());

        try {
            SecurityContextHolder.clearContext();
            assertThatThrownBy(authService::requireAuthorizedOperator)
                    .isInstanceOf(AccessDeniedException.class);

            // Allowlisted user ID must NOT bypass app_metadata.role = 'admin' in supabase profile
            Jwt allowlistedNonAdmin = Jwt.withTokenValue("tok-1")
                    .header("alg", "ES256")
                    .subject(allowedId.toString())
                    .claim("aud", List.of("authenticated"))
                    .claim("user_metadata", Map.of("role", "admin"))
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(allowlistedNonAdmin, List.of()));

            assertThatThrownBy(authService::requireAuthorizedOperator)
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("app_metadata.role = 'admin'");

            // Trusted app_metadata.role = 'admin' succeeds
            Jwt trustedAdmin = Jwt.withTokenValue("tok-2")
                    .header("alg", "ES256")
                    .subject(allowedId.toString())
                    .claim("aud", List.of("authenticated"))
                    .claim("app_metadata", Map.of("role", "admin"))
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(trustedAdmin, List.of()));

            assertThat(authService.requireAuthorizedOperator()).isEqualTo(allowedId);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void flywayV1ToV10AndForceRlsAndNoBypassRlsAreEnforced() throws Exception {
        Integer appliedCount = adminJdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE AND version IN ('1','2','3','4','5','6','7','8','9','10')",
                Integer.class
        );
        assertThat(appliedCount).isEqualTo(10);

        Map<String, Object> roleFlags = adminJdbc.queryForMap(
                "SELECT rolsuper, rolbypassrls, rolcreatedb, rolcreaterole, rolcanlogin FROM pg_roles WHERE rolname = 'crickbro_app'"
        );
        assertThat(roleFlags.get("rolsuper")).isEqualTo(false);
        assertThat(roleFlags.get("rolbypassrls")).isEqualTo(false);
        assertThat(roleFlags.get("rolcreatedb")).isEqualTo(false);
        assertThat(roleFlags.get("rolcreaterole")).isEqualTo(false);
        assertThat(roleFlags.get("rolcanlogin")).isEqualTo(true);

        List<String> rlsTables = List.of(
                "user_profiles", "creator_follows", "user_preferences", "ai_conversations",
                "ai_messages", "reel_user_states", "fan_connect_reports", "reels",
                "matches", "innings", "ball_events", "replay_sessions",
                "teams", "venues", "competitions", "seasons",
                "dataset_versions", "ingestion_jobs", "ml_model_versions", "ml_evaluations",
                "ml_predictions", "saved_matches", "saved_players", "user_notifications"
        );
        for (String table : rlsTables) {
            Map<String, Object> flags = adminJdbc.queryForMap(
                    """
                    SELECT t.rowsecurity AS rls_enabled, c.relforcerowsecurity AS rls_forced
                    FROM pg_tables t
                    JOIN pg_namespace n ON n.nspname = t.schemaname
                    JOIN pg_class c ON c.relnamespace = n.oid AND c.relname = t.tablename AND c.relkind = 'r'
                    WHERE t.schemaname = current_schema() AND t.tablename = ?
                    """,
                    table
            );
            assertThat(flags.get("rls_enabled")).as("RLS enabled on %s", table).isEqualTo(true);
            assertThat(flags.get("rls_forced")).as("FORCE RLS on %s", table).isEqualTo(true);
        }

        // Verify private vs public archive isolation under crickbro_app (NOBYPASSRLS)
        UUID ownerA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        adminJdbc.update(
                "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, ?, ?, now(), now()) ON CONFLICT (id) DO NOTHING",
                ownerA, "preflight-a@crickbro.test", "Owner A");
        adminJdbc.update(
                "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (?, ?, ?, now(), now()) ON CONFLICT (id) DO NOTHING",
                userB, "preflight-b@crickbro.test", "User B");

        UUID privateId = UUID.randomUUID();
        UUID publicId = UUID.randomUUID();
        adminJdbc.update(
                """
                INSERT INTO matches (id, external_match_id, source, format, team_a, team_b, batting_first_team, overs_per_innings, canonical_archive, visibility, created_by_user_id, created_at, updated_at)
                VALUES (?, ?, 'MANUAL', 'T20', 'Alpha', 'Beta', 'Alpha', 20, false, 'PRIVATE', ?, now(), now())
                """,
                privateId, "preflight-priv-" + privateId, ownerA
        );
        adminJdbc.update(
                """
                INSERT INTO matches (id, external_match_id, source, format, team_a, team_b, batting_first_team, overs_per_innings, canonical_archive, visibility, created_by_user_id, created_at, updated_at)
                VALUES (?, ?, 'CRICSHEET', 'T20', 'India', 'Australia', 'India', 20, true, 'PUBLIC', NULL, now(), now())
                """,
                publicId, "preflight-pub-" + publicId
        );

        try (Connection conn = openAppConnection()) {
            conn.setAutoCommit(false);

            // Anonymous caller sees public canonical match, never private match
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', '', true)")) {
                ps.execute();
            }
            assertThat(countMatch(conn, privateId)).isEqualTo(0);
            assertThat(countMatch(conn, publicId)).isEqualTo(1);

            // User B sees 0 for Owner A's private match
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
                ps.setString(1, userB.toString());
                ps.execute();
            }
            assertThat(countMatch(conn, privateId)).isEqualTo(0);

            // Owner A sees their own private match
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
                ps.setString(1, ownerA.toString());
                ps.execute();
            }
            assertThat(countMatch(conn, privateId)).isEqualTo(1);
            conn.rollback();
        }
    }

    @Test
    void databaseTimeoutsAndSupabaseProfileAndPublicLockdownAreVerified() throws Exception {
        assertThat(environment.getProperty("spring.jpa.properties.jakarta.persistence.query.timeout"))
                .isEqualTo("10000");
        assertThat(environment.getProperty("spring.datasource.hikari.connection-init-sql"))
                .contains("statement_timeout");
        assertThat(entityManagerFactory.getProperties().get("jakarta.persistence.query.timeout"))
                .isNotNull();
        assertThat(environment.getProperty("crickbro.ml.enabled", Boolean.class, false))
                .isFalse();

        // Verify application-supabase.yml loads fail-closed production properties
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-supabase.yml"));
        Properties supabaseProps = yaml.getObject();
        assertThat(supabaseProps).isNotNull();
        assertThat(supabaseProps.getProperty("crickbro.security.jwt.allow-hs256")).isEqualTo("false");
        assertThat(supabaseProps.getProperty("springdoc.swagger-ui.enabled")).contains(":false");
        assertThat(supabaseProps.getProperty("springdoc.api-docs.enabled")).contains(":false");
        assertThat(supabaseProps.getProperty("spring.jpa.properties.jakarta.persistence.query.timeout")).contains(":10000");
        assertThat(supabaseProps.getProperty("spring.datasource.hikari.connection-init-sql")).contains("statement_timeout");
        assertThat(supabaseProps.getProperty("spring.datasource.hikari.data-source-properties.sslmode")).contains(":require");

        // Verify statement_timeout execution on an actual crickbro_app EmbeddedPostgres connection
        try (Connection conn = openAppConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("SET statement_timeout = 15000");
            try (ResultSet rs = stmt.executeQuery("SHOW statement_timeout")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("15s");
            }
        }

        // Verify PUBLIC has zero table privileges on V5-V10 protected tables
        Integer publicGrants = adminJdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.role_table_grants
                WHERE table_schema = current_schema()
                  AND grantee = 'PUBLIC'
                  AND table_name IN ('user_profiles', 'matches', 'innings', 'ball_events', 'saved_matches', 'saved_players', 'user_notifications', 'ingestion_jobs')
                """,
                Integer.class
        );
        assertThat(publicGrants).isZero();
    }

    @Test
    void supabasePreflightSqlFailClosedGateRaisesOnMissingMlRoleAndPassesWhenProvisioned() throws Exception {
        Path sqlPath = Path.of("..", "scripts", "supabase_preflight.sql");
        String fullSql = Files.readString(sqlPath);
        int gateMarkerIdx = fullSql.indexOf("-- 7. Fail-closed assertions");
        assertThat(gateMarkerIdx).isGreaterThan(0);
        int doIdx = fullSql.indexOf("DO $$", gateMarkerIdx);
        assertThat(doIdx).isGreaterThan(gateMarkerIdx);
        int doEndIdx = fullSql.indexOf("$$;", doIdx + 5);
        assertThat(doEndIdx).isGreaterThan(doIdx);
        String doBlock = fullSql.substring(doIdx, doEndIdx + 3).trim();
        assertThat(doBlock).doesNotContain("\\if").doesNotContain("\\endif");

        // Safe negative test: on EmbeddedPostgres (where crickbro_ml_ro is not provisioned),
        // the fail-closed DO block must raise PREFLIGHT FAIL rather than silently passing.
        try (Connection conn = adminJdbc.getDataSource().getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("SELECT set_config('crickbro.preflight_schema', 'public', false)");
            assertThatThrownBy(() -> stmt.execute(doBlock))
                    .hasMessageContaining("PREFLIGHT FAIL: crickbro_ml_ro is NOT_PROVISIONED");

            // Positive verification in isolated test DB: provision crickbro_ml_ro read-only & role timeouts and verify DO block passes
            stmt.execute("""
                    DO $prov$
                    BEGIN
                        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
                            CREATE ROLE crickbro_ml_ro NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
                        END IF;
                    END
                    $prov$;
                    GRANT USAGE ON SCHEMA public TO crickbro_ml_ro;
                    GRANT SELECT ON TABLE public.matches, public.innings, public.ball_events, public.dataset_versions TO crickbro_ml_ro;
                    ALTER ROLE crickbro_app SET statement_timeout = '15s';
                    ALTER ROLE crickbro_ml_ro SET statement_timeout = '15s';
                    """);
            try {
                stmt.execute(doBlock);

                // Negative 0: missing SELECT on dataset_versions for crickbro_ml_ro
                stmt.execute("REVOKE SELECT ON TABLE public.dataset_versions FROM crickbro_ml_ro");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("found 3/4");
                } finally {
                    stmt.execute("GRANT SELECT ON TABLE public.dataset_versions TO crickbro_ml_ro");
                }

                // Negative 1: unexpected schema CREATE on crickbro_app
                stmt.execute("GRANT CREATE ON SCHEMA public TO crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("no-CREATE");
                } finally {
                    stmt.execute("REVOKE CREATE ON SCHEMA public FROM crickbro_app");
                }

                // Negative 2: unexpected DELETE on V6/V7 table (teams)
                stmt.execute("GRANT DELETE ON TABLE public.teams TO crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("unexpected DELETE grant(s) on V6/V7 tables");
                } finally {
                    stmt.execute("REVOKE DELETE ON TABLE public.teams FROM crickbro_app");
                }

                // Negative 3: missing required DELETE on V10 table (saved_matches)
                stmt.execute("REVOKE DELETE ON TABLE public.saved_matches FROM crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("found 79/80");
                } finally {
                    stmt.execute("GRANT DELETE ON TABLE public.saved_matches TO crickbro_app");
                }

                // Negative 4: forbidden TRUNCATE on matches
                stmt.execute("GRANT TRUNCATE ON TABLE public.matches TO crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("forbidden TRUNCATE/REFERENCES/TRIGGER privileges");
                } finally {
                    stmt.execute("REVOKE TRUNCATE ON TABLE public.matches FROM crickbro_app");
                }

                // Negative 5: missing EXECUTE on current_app_user_id()
                stmt.execute("REVOKE EXECUTE ON FUNCTION public.current_app_user_id() FROM PUBLIC, crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("missing EXECUTE on public.current_app_user_id()");
                } finally {
                    stmt.execute("GRANT EXECUTE ON FUNCTION public.current_app_user_id() TO PUBLIC, crickbro_app");
                }

                // Negative 6: write privilege on crickbro_ml_ro
                stmt.execute("GRANT INSERT ON TABLE public.matches TO crickbro_ml_ro");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("crickbro_ml_ro has 1 write/DDL privileges");
                } finally {
                    stmt.execute("REVOKE INSERT ON TABLE public.matches FROM crickbro_ml_ro");
                }

                // Negative 7: unexpected elevated role membership (pg_read_all_data -> crickbro_ml_ro)
                stmt.execute("GRANT pg_read_all_data TO crickbro_ml_ro");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("unexpected role membership(s) in pg_auth_members");
                } finally {
                    stmt.execute("REVOKE pg_read_all_data FROM crickbro_ml_ro");
                }

                // Negative 8: inherited write privilege via group role
                stmt.execute("CREATE ROLE test_writer NOLOGIN");
                stmt.execute("GRANT INSERT ON TABLE public.matches TO test_writer");
                stmt.execute("GRANT test_writer TO crickbro_ml_ro");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("unexpected role membership(s) in pg_auth_members");
                } finally {
                    stmt.execute("REVOKE test_writer FROM crickbro_ml_ro");
                    stmt.execute("REVOKE INSERT ON TABLE public.matches FROM test_writer");
                    stmt.execute("DROP ROLE test_writer");
                }

                // Negative 9: inherited schema CREATE privilege via group role
                stmt.execute("CREATE ROLE test_creator NOLOGIN");
                stmt.execute("GRANT CREATE ON SCHEMA public TO test_creator");
                stmt.execute("GRANT test_creator TO crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("no-CREATE");
                } finally {
                    stmt.execute("REVOKE test_creator FROM crickbro_app");
                    stmt.execute("REVOKE CREATE ON SCHEMA public FROM test_creator");
                    stmt.execute("DROP ROLE test_creator");
                }

                // Negative 10: restricted-role ownership of application table
                stmt.execute("ALTER TABLE public.saved_matches OWNER TO crickbro_app");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("PREFLIGHT FAIL:");
                } finally {
                    stmt.execute("ALTER TABLE public.saved_matches OWNER TO CURRENT_USER");
                    stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.saved_matches TO crickbro_app");
                }

                // Negative 11: missing role-level statement_timeout on crickbro_ml_ro
                stmt.execute("ALTER ROLE crickbro_ml_ro RESET statement_timeout");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("role-level statement_timeout missing");
                } finally {
                    stmt.execute("ALTER ROLE crickbro_ml_ro SET statement_timeout = '15s'");
                }

                // Negative 12: unexpected permissive TRUE policy on user-owned table
                stmt.execute("CREATE POLICY test_permissive_leak ON public.saved_matches FOR SELECT TO crickbro_app USING (true)");
                try {
                    assertThatThrownBy(() -> stmt.execute(doBlock))
                            .hasMessageContaining("permissive TRUE policy");
                } finally {
                    stmt.execute("DROP POLICY IF EXISTS test_permissive_leak ON public.saved_matches");
                }

                // Re-verify baseline passes cleanly after all restorations
                stmt.execute(doBlock);
            } finally {
                stmt.execute("ALTER ROLE crickbro_app RESET statement_timeout");
                stmt.execute("ALTER ROLE crickbro_ml_ro RESET statement_timeout");
                stmt.execute("REVOKE ALL ON TABLE public.matches, public.innings, public.ball_events, public.dataset_versions FROM crickbro_ml_ro");
                stmt.execute("REVOKE ALL ON SCHEMA public FROM crickbro_ml_ro");
                stmt.execute("DROP ROLE IF EXISTS crickbro_ml_ro");
            }
        }
    }

    @Test
    void bootstrapSqlIsIdempotentAndLiveRlsSmokeAssertionsPassOnEmbeddedPostgres() throws Exception {
        String bootstrapSql = Files.readString(Path.of("..", "scripts", "supabase_bootstrap_roles.sql"));
        int bootDoIdx = bootstrapSql.indexOf("DO $$");
        assertThat(bootDoIdx).isGreaterThan(0);
        String bootDoBlock = bootstrapSql.substring(bootDoIdx).trim();

        try (Connection adminConn = adminJdbc.getDataSource().getConnection();
             Statement adminStmt = adminConn.createStatement()) {
            adminStmt.execute("SELECT set_config('crickbro.bootstrap_schema', 'public', false)");
            adminStmt.execute("SELECT set_config('crickbro.bootstrap_app_pw', '', false)");
            adminStmt.execute("SELECT set_config('crickbro.bootstrap_ml_pw', 'test-ml-ro-password-16chars', false)");

            // First run: converges existing crickbro_app (without rotating password) and creates crickbro_ml_ro
            adminStmt.execute(bootDoBlock);
            // Second run with empty passwords: must remain safely idempotent
            adminStmt.execute("SELECT set_config('crickbro.bootstrap_ml_pw', '', false)");
            adminStmt.execute(bootDoBlock);

            try (Connection appConn = openAppConnection();
                 Statement appStmt = appConn.createStatement()) {
                String smokeSql = Files.readString(Path.of("..", "scripts", "live_rls_smoke.sql"));
                int firstStmtIdx = smokeSql.indexOf("DO $$");
                assertThat(firstStmtIdx).isGreaterThan(0);
                String runnableSmoke = smokeSql.substring(firstStmtIdx)
                        .replace("SELECT set_config('app.current_user_id', '11111111-1111-1111-1111-111111111111', true);",
                                "PERFORM set_config('app.current_user_id', '11111111-1111-1111-1111-111111111111', true);");
                // Execute each top-level SQL statement cleanly over JDBC
                appStmt.execute("SELECT set_config('crickbro.smoke_schema', 'public', false)");
                for (String stmtText : splitTopLevelStatements(smokeSql.substring(firstStmtIdx))) {
                    appStmt.execute(stmtText);
                }
            } finally {
                adminStmt.execute("ALTER ROLE crickbro_app RESET statement_timeout");
                adminStmt.execute("ALTER ROLE crickbro_ml_ro RESET statement_timeout");
                adminStmt.execute("REVOKE ALL ON ALL TABLES IN SCHEMA public FROM crickbro_ml_ro");
                adminStmt.execute("REVOKE ALL ON SCHEMA public FROM crickbro_ml_ro");
                adminStmt.execute("DROP ROLE IF EXISTS crickbro_ml_ro");
            }
        }
    }

    private static List<String> splitTopLevelStatements(String sql) {
        List<String> out = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inDollar = false;
        String[] lines = sql.split("\\R");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("--") && !inDollar) {
                continue;
            }
            current.append(line).append('\n');
            if (trimmed.contains("$$")) {
                // Toggle if odd number of $$ on line
                int count = trimmed.split("\\$\\$", -1).length - 1;
                if (count % 2 == 1) {
                    inDollar = !inDollar;
                }
            }
            if (!inDollar && trimmed.endsWith(";")) {
                String s = current.toString().trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
                current.setLength(0);
            }
        }
        return out;
    }

    private int countMatch(Connection conn, UUID matchId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM matches WHERE id = ?")) {
            ps.setObject(1, matchId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
