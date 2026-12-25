package com.crickbro;

import com.crickbro.support.PostgresIntegrationTestSupport;
import com.zaxxer.hikari.HikariDataSource;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SupabaseAndHealthIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSource dataSource;

    @Test
    void actuatorHealthExposesDatabaseReadinessComponentWithoutSecrets() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"))
                .andExpect(jsonPath("$.components.db.details").doesNotExist());

        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertThat(hikari.getPoolName()).isEqualTo("CrickBroHikariPool");
    }

    @Test
    void actuatorLivenessIsAccessibleAnonymouslyWhileProtectedEndpointsRemainClosed() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/preferences"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void supabaseProfileDefinesSslRequireAndDedicatedSchemaDefaults() {
        ClassPathResource resource = new ClassPathResource("application-supabase.yml");
        assertThat(resource.exists()).isTrue();

        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(resource);
        Properties props = yaml.getObject();

        assertThat(props).isNotNull();
        assertThat(props.getProperty("spring.datasource.url")).isEqualTo("${SUPABASE_DB_URL}");
        assertThat(props.getProperty("spring.datasource.username")).isEqualTo("${SUPABASE_DB_USERNAME}");
        assertThat(props.getProperty("spring.datasource.password")).isEqualTo("${SUPABASE_DB_PASSWORD}");
        assertThat(props.getProperty("spring.datasource.hikari.data-source-properties.sslmode"))
                .isEqualTo("${SUPABASE_DB_SSLMODE:require}");
        assertThat(props.getProperty("spring.flyway.default-schema"))
                .isEqualTo("${CRICKBRO_DB_SCHEMA:crickbro}");
        assertThat(props.getProperty("spring.jpa.properties.hibernate.default_schema"))
                .isEqualTo("${CRICKBRO_DB_SCHEMA:crickbro}");
    }

    @Test
    void supabaseProfileFailsFastWhenSupabaseEnvVarsAreMissing() {
        SpringApplication app = new SpringApplication(CrickBroApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setAdditionalProfiles("supabase");
        app.setDefaultProperties(Map.of(
                "spring.config.location", "classpath:/application.yml,classpath:/application-supabase.yml"
        ));

        assertThatThrownBy(() -> {
            try (ConfigurableApplicationContext ignored = app.run(
                    "--crickbro.env-file=__disabled__.env",
                    "--crickbro.parent-env-file=__disabled__.env"
            )) {
                // should fail before startup completes
            }
        }).hasStackTraceContaining("SUPABASE_MIGRATION_URL");
    }

    @Test
    void supabaseProfileMigratesTablesIntoDedicatedCrickbroSchemaUsingSupabaseEnvProperties() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            String url = pg.getJdbcUrl("postgres", "postgres");
            SpringApplication app = new SpringApplication(CrickBroApplication.class);
            app.setWebApplicationType(WebApplicationType.NONE);
            app.setAdditionalProfiles("supabase");
            try (ConfigurableApplicationContext ctx = app.run(
                    "--crickbro.env-file=__disabled__.env",
                    "--crickbro.parent-env-file=__disabled__.env",
                    "--SUPABASE_DB_URL=" + url,
                    "--SUPABASE_DB_USERNAME=postgres",
                    "--SUPABASE_DB_PASSWORD=",
                    "--SUPABASE_MIGRATION_URL=" + url,
                    "--SUPABASE_MIGRATION_USERNAME=postgres",
                    "--SUPABASE_MIGRATION_PASSWORD=",
                    "--SUPABASE_DB_SSLMODE=disable",
                    "--CRICKBRO_DB_SCHEMA=crickbro",
                    "--CRICKET_API_KEY=",
                    "--SUPABASE_JWKS_URI=https://test.supabase.co/auth/v1/.well-known/jwks.json",
                    "--SUPABASE_JWT_ISSUER_URI=https://test.supabase.co/auth/v1"
            )) {
                HikariDataSource ds = ctx.getBean(HikariDataSource.class);
                assertThat(ds.getJdbcUrl()).isEqualTo(url);
                assertThat(ds.getPoolName()).isEqualTo("CrickBroSupabasePool");

                JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
                List<String> crickbroTables = jdbc.queryForList(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema = 'crickbro'",
                        String.class
                );
                assertThat(crickbroTables).contains(
                        "matches", "innings", "ball_events", "players", "user_preferences"
                );
                List<String> publicTables = jdbc.queryForList(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                        String.class
                );
                assertThat(publicTables).doesNotContain("matches", "ball_events");
            }
        }
    }
}
