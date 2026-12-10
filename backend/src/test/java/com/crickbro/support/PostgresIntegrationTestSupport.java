package com.crickbro.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.IOException;

/**
 * Shared PostgreSQL test harness: uses Testcontainers PostgreSQL when Docker is available,
 * and falls back to EmbeddedPostgres on machines without Docker (e.g., local Windows).
 */
public abstract class PostgresIntegrationTestSupport {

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
        registry.add("spring.flyway.default-schema", () -> "public");
        registry.add("spring.flyway.schemas", () -> "public");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "public");
        registry.add("crickbro.cricket-api.api-key", () -> "");
    }
}
