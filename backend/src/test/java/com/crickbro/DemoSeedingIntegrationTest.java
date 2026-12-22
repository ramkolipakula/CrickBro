package com.crickbro;

import com.crickbro.social.ReelRepository;
import com.crickbro.social.ReelsService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.security.SecureRandom;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DemoSeedingIntegrationTest {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static String ephemeralTestJwtSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Test
    void defaultConfigurationDisablesDemoReelSeedingOnStartupAndWhenInvokedDirectly() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            SpringApplication app = new SpringApplication(CrickBroApplication.class);
            app.setWebApplicationType(WebApplicationType.SERVLET);
            try (ConfigurableApplicationContext ctx = app.run(
                    "--server.port=0",
                    "--crickbro.env-file=__disabled__.env",
                    "--crickbro.parent-env-file=__disabled__.env",
                    "--SUPABASE_DB_URL=" + pg.getJdbcUrl("postgres", "postgres"),
                    "--SUPABASE_DB_USERNAME=postgres",
                    "--SUPABASE_DB_PASSWORD=",
                    "--CRICKBRO_DB_SCHEMA=public",
                    "--CRICKET_API_KEY=",
                    "--crickbro.security.jwt.secret=" + ephemeralTestJwtSecret()
            )) {
                ReelRepository reelRepository = ctx.getBean(ReelRepository.class);
                ReelsService reelsService = ctx.getBean(ReelsService.class);

                // Verifies actual default configuration (no property override, no pre-test deleteAll)
                assertThat(reelRepository.count()).isZero();

                reelsService.seedInitialReelsIfEmpty();
                assertThat(reelRepository.count()).isZero();

                MockMvc mockMvc = MockMvcBuilders
                        .webAppContextSetup((WebApplicationContext) ctx)
                        .apply(springSecurity())
                        .build();
                mockMvc.perform(get("/api/reels").param("tab", "for_you").param("clientId", "seed-check-client"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(0));
            }
        }
    }

    @Test
    void devProfileEnablesIdempotentDemoReelSeeding() throws Exception {
        assertThat(new ClassPathResource("application-dev.yml").exists()).isTrue();

        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            SpringApplication app = new SpringApplication(CrickBroApplication.class);
            app.setWebApplicationType(WebApplicationType.NONE);
            app.setAdditionalProfiles("dev");
            try (ConfigurableApplicationContext ctx = app.run(
                    "--crickbro.env-file=__disabled__.env",
                    "--crickbro.parent-env-file=__disabled__.env",
                    "--SUPABASE_DB_URL=" + pg.getJdbcUrl("postgres", "postgres"),
                    "--SUPABASE_DB_USERNAME=postgres",
                    "--SUPABASE_DB_PASSWORD=",
                    "--CRICKBRO_DB_SCHEMA=public",
                    "--CRICKET_API_KEY=",
                    "--crickbro.security.jwt.secret=" + ephemeralTestJwtSecret()
            )) {
                ReelRepository devReels = ctx.getBean(ReelRepository.class);
                ReelsService devService = ctx.getBean(ReelsService.class);

                long initialCount = devReels.count();
                assertThat(initialCount).isEqualTo(4);

                devService.seedInitialReelsIfEmpty();
                assertThat(devReels.count()).isEqualTo(4);
            }
        }
    }
}
