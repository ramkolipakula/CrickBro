package com.crickbro.config;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;
import java.io.Closeable;
import java.lang.reflect.Method;

/**
 * Provides an in-process PostgreSQL instance for local Windows development
 * when Docker or a standalone PostgreSQL server is not available.
 * Activate via Maven profile -Pembedded-pg and Spring profile embedded-pg.
 */
@Configuration
@Profile("embedded-pg")
public class EmbeddedPostgresConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedPostgresConfig.class);
    private Closeable embeddedPostgres;

    @Bean
    @Primary
    public DataSource dataSource() {
        try {
            Class<?> epClass = Class.forName("io.zonky.test.db.postgres.embedded.EmbeddedPostgres");
            Object builder = epClass.getMethod("builder").invoke(null);
            Object instance = builder.getClass().getMethod("start").invoke(builder);
            this.embeddedPostgres = (Closeable) instance;
            int port = (Integer) epClass.getMethod("getPort").invoke(instance);
            Method getPostgresDb = epClass.getMethod("getPostgresDatabase");
            log.info("Started Embedded PostgreSQL on port {}", port);
            return (DataSource) getPostgresDb.invoke(instance);
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException(
                    "Spring profile 'embedded-pg' requires Maven profile '-Pembedded-pg' on the runtime classpath.",
                    ex);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Failed to initialize Embedded PostgreSQL", ex);
        }
    }

    @PreDestroy
    public void stopEmbeddedPostgres() throws Exception {
        if (embeddedPostgres != null) {
            log.info("Stopping Embedded PostgreSQL instance");
            embeddedPostgres.close();
        }
    }
}
