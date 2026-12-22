package com.crickbro;

import com.crickbro.social.ReelRepository;
import com.crickbro.social.ReelsService;
import com.crickbro.support.PostgresIntegrationTestSupport;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.TestPropertySource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "crickbro.seed.demo-data=false")
class DemoSeedingIntegrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReelRepository reelRepository;

    @Autowired
    private ReelsService reelsService;

    @BeforeEach
    void clearReels() {
        reelRepository.deleteAll();
    }

    @AfterEach
    void clearReelsAfterTest() {
        reelRepository.deleteAll();
    }

    @Test
    void defaultConfigurationDisablesDemoReelSeedingOnStartupAndWhenInvokedDirectly() throws Exception {
        assertThat(reelRepository.count()).isZero();

        reelsService.seedInitialReelsIfEmpty();
        assertThat(reelRepository.count()).isZero();

        mockMvc.perform(get("/api/reels").param("tab", "for_you").param("clientId", "seed-check-client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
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
                    "--crickbro.security.jwt.secret=crickbro-test-hs256-signing-secret-32-bytes-min"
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
