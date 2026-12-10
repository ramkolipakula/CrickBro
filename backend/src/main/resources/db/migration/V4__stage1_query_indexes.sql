-- Additive indexes for targeted queries in Stage 1 (player profile, scenario matching, match/reel/AI feeds).
CREATE INDEX IF NOT EXISTS idx_ball_events_bowler_player_id ON ball_events (bowler_player_id);
CREATE INDEX IF NOT EXISTS idx_ball_events_dismissed_player_id ON ball_events (dismissed_player_id);
CREATE INDEX IF NOT EXISTS idx_ball_events_lower_batter ON ball_events (LOWER(batter));
CREATE INDEX IF NOT EXISTS idx_ball_events_lower_bowler ON ball_events (LOWER(bowler));
CREATE INDEX IF NOT EXISTS idx_ball_events_lower_dismissed_batter ON ball_events (LOWER(dismissed_batter));

CREATE INDEX IF NOT EXISTS idx_matches_created_at ON matches (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_matches_canonical_date_created ON matches (canonical_archive, format, match_date DESC, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_reels_created_at ON reels (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_conversations_updated_at ON ai_conversations (updated_at DESC);
