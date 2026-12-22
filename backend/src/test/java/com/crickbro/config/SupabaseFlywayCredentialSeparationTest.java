package com.crickbro.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SupabaseFlywayCredentialSeparationTest {

    private ConfigurableEnvironment loadSupabaseEnv(Map<String, Object> envVars) throws IOException {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("testEnv", envVars));
        List<PropertySource<?>> loaded = new YamlPropertySourceLoader()
                .load("application-supabase", new ClassPathResource("application-supabase.yml"));
        for (PropertySource<?> ps : loaded) {
            env.getPropertySources().addLast(ps);
        }
        return env;
    }

    @Test
    void dedicatedMigrationCredentialsResolveSeparatelyFromRuntime() throws IOException {
        ConfigurableEnvironment env = loadSupabaseEnv(Map.of(
                "SUPABASE_DB_URL", "jdbc:postgresql://pooler.example:6543/postgres?sslmode=require",
                "SUPABASE_DB_USERNAME", "crickbro_app.ref",
                "SUPABASE_DB_PASSWORD", "rt-secret",
                "SUPABASE_MIGRATION_URL", "jdbc:postgresql://pooler.example:5432/postgres?sslmode=require",
                "SUPABASE_MIGRATION_USERNAME", "postgres.ref",
                "SUPABASE_MIGRATION_PASSWORD", "mig-secret"
        ));

        assertEquals("jdbc:postgresql://pooler.example:6543/postgres?sslmode=require", env.getProperty("spring.datasource.url"));
        assertEquals("crickbro_app.ref", env.getProperty("spring.datasource.username"));
        assertEquals("jdbc:postgresql://pooler.example:5432/postgres?sslmode=require", env.getProperty("spring.flyway.url"));
        assertEquals("postgres.ref", env.getProperty("spring.flyway.user"));
        assertEquals("mig-secret", env.getProperty("spring.flyway.password"));
    }

    @Test
    void missingMigrationCredentialsFailClosedWithoutFallingBackToRuntime() throws IOException {
        ConfigurableEnvironment env = loadSupabaseEnv(Map.of(
                "SUPABASE_DB_URL", "jdbc:postgresql://pooler.example:6543/postgres?sslmode=require",
                "SUPABASE_DB_USERNAME", "crickbro_app.ref",
                "SUPABASE_DB_PASSWORD", "RUNTIME_SECRET_DO_NOT_LEAK"
        ));

        IllegalArgumentException urlEx = assertThrows(IllegalArgumentException.class,
                () -> env.getRequiredProperty("spring.flyway.url"));
        assertFalse(urlEx.getMessage().contains("RUNTIME_SECRET_DO_NOT_LEAK"));

        IllegalArgumentException userEx = assertThrows(IllegalArgumentException.class,
                () -> env.getRequiredProperty("spring.flyway.user"));
        assertFalse(userEx.getMessage().contains("RUNTIME_SECRET_DO_NOT_LEAK"));

        IllegalArgumentException passEx = assertThrows(IllegalArgumentException.class,
                () -> env.getRequiredProperty("spring.flyway.password"));
        assertFalse(passEx.getMessage().contains("RUNTIME_SECRET_DO_NOT_LEAK"));
    }

    @Test
    void localDevProfileDoesNotRequireSupabaseMigrationVars() throws IOException {
        StandardEnvironment env = new StandardEnvironment();
        List<PropertySource<?>> loaded = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        for (PropertySource<?> ps : loaded) {
            env.getPropertySources().addLast(ps);
        }
        assertEquals("jdbc:postgresql://localhost:5432/crickbro", env.getProperty("spring.flyway.url"));
        assertFalse(env.getProperty("spring.flyway.url").contains("SUPABASE_MIGRATION"));
    }
}
