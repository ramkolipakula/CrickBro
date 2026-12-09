package com.crickbro;

import com.crickbro.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SchemaMigrationTest extends PostgresIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayCreatesExpectedTables() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class
        );
        assertThat(tables).contains(
                "matches",
                "innings",
                "ball_events",
                "replay_sessions",
                "players",
                "player_aliases",
                "player_matchup_stats",
                "historical_tactical_events",
                "reels",
                "reel_comments",
                "reel_user_states",
                "ai_conversations",
                "ai_messages",
                "fan_connect_reports",
                "user_preferences"
        );
    }
}
