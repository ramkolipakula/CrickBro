package com.crickbro.config;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;
import java.io.IOException;

/**
 * Provides an in-process PostgreSQL instance for local Windows development
 * when Docker or a standalone PostgreSQL server is not available.
 */
@Configuration
@Profile("embedded-pg")
public class EmbeddedPostgresConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedPostgresConfig.class);
    private EmbeddedPostgres embeddedPostgres;

    @Bean
    @Primary
    public DataSource dataSource() throws IOException {
        log.info("Starting Embedded PostgreSQL instance for local profile 'embedded-pg'");
        this.embeddedPostgres = EmbeddedPostgres.builder().start();
        log.info("Embedded PostgreSQL started on port {}", embeddedPostgres.getPort());
        return embeddedPostgres.getPostgresDatabase();
    }

    @PreDestroy
    public void stopEmbeddedPostgres() throws IOException {
        if (embeddedPostgres != null) {
            log.info("Stopping Embedded PostgreSQL instance");
            embeddedPostgres.close();
        }
    }
}
