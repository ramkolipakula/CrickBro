package com.crickbro.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Shared PostgreSQL test harness: uses Testcontainers PostgreSQL when Docker is available,
 * and falls back to EmbeddedPostgres on machines without Docker (e.g., local Windows).
 */
public abstract class PostgresIntegrationTestSupport {

    protected static final String APP_ROLE_USERNAME = "crickbro_app";
    protected static final String APP_ROLE_PASSWORD = "crickbro_app_test";

    private static final String JDBC_URL;
    private static final String USERNAME;
    private static final String PASSWORD;

    private static PostgreSQLContainer<?> container;
    private static EmbeddedPostgres embeddedPostgres;

    static {
        System.setProperty("crickbro.env-file", "__disabled__.env");
        System.setProperty("crickbro.parent-env-file", "__disabled__.env");
        if (isDockerAvailable()) {
            container = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("crickbro_test")
                    .withUsername("crickbro")
                    .withPassword("crickbro");
            container.start();
            JDBC_URL = container.getJdbcUrl();
            USERNAME = container.getUsername();
            PASSWORD = container.getPassword();
        } else {
            try {
                embeddedPostgres = EmbeddedPostgres.builder().start();
                JDBC_URL = embeddedPostgres.getJdbcUrl("postgres", "postgres");
                USERNAME = "postgres";
                PASSWORD = "";
            } catch (IOException e) {
                throw new IllegalStateException("Failed to start EmbeddedPostgres fallback", e);
            }
        }
        bootstrapAppRole();
    }

    private static void bootstrapAppRole() {
        try (Connection conn = DriverManager.getConnection(JDBC_URL, USERNAME, PASSWORD);
             Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    DO $$
                    BEGIN
                        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
                            CREATE ROLE crickbro_app
                                LOGIN
                                PASSWORD 'crickbro_app_test'
                                NOSUPERUSER
                                NOCREATEDB
                                NOCREATEROLE
                                NOREPLICATION
                                NOBYPASSRLS;
                        END IF;
                    END
                    $$;
                    """);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to bootstrap crickbro_app test role", e);
        }
    }

    protected static String jdbcUrl() {
        return JDBC_URL;
    }

    protected static String adminUsername() {
        return USERNAME;
    }

    protected static String adminPassword() {
        return PASSWORD;
    }

    private static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JDBC_URL);
        registry.add("spring.datasource.username", () -> USERNAME);
        registry.add("spring.datasource.password", () -> PASSWORD);
        registry.add("spring.flyway.url", () -> JDBC_URL);
        registry.add("spring.flyway.user", () -> USERNAME);
        registry.add("spring.flyway.password", () -> PASSWORD);
        registry.add("spring.flyway.default-schema", () -> "public");
        registry.add("spring.flyway.schemas", () -> "public");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "public");
        registry.add("crickbro.cricket-api.api-key", () -> "");
        registry.add("crickbro.ingestion.allowed-user-ids", () -> JwtTestHelper.DEFAULT_USER_ID.toString());
        registry.add("crickbro.security.jwt.secret", () -> "crickbro-test-hs256-signing-secret-32-bytes-min");
        registry.add("crickbro.security.jwt.issuer-uri", () -> "https://test.supabase.co/auth/v1");
        registry.add("crickbro.security.jwt.audience", () -> "authenticated");
    }
}
