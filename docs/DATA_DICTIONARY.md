# CrickBro — Data Dictionary & Metric Definitions

## 1. Core Database Tables (PostgreSQL via Flyway)

### `matches`
| Column | Type | Constraints / Notes |
|---|---|---|
| `id` | `UUID` | Primary key |
| `team_a` | `VARCHAR(120)` | `NOT NULL` |
| `team_b` | `VARCHAR(120)` | `NOT NULL` |
| `batting_first_team` | `VARCHAR(120)` | `NOT NULL` |
| `venue` | `VARCHAR(200)` | Nullable |
| `match_date` | `DATE` | Nullable |
| `overs_per_innings` | `INTEGER` | Nullable for `TEST`; `CHECK (overs_per_innings IS NULL OR overs_per_innings BETWEEN 1 AND 100)` |
| `format` | `VARCHAR(16)` | `NOT NULL DEFAULT 'T20'` (`T20`, `ODI`, `TEST`, `OTHER`) |
| `competition` | `VARCHAR(200)` | Competition/event name from Cricsheet `info.event.name` |
| `season` | `VARCHAR(32)` | Season label from Cricsheet `info.season` |
| `match_number` | `VARCHAR(64)` | Event match number or stage |
| `outcome_type` | `VARCHAR(32)` | `IN_PROGRESS`, `WIN`, `TIE`, `DRAW`, `NO_RESULT` |
| `winner_team` | `VARCHAR(120)` | Winner name or `NULL` for tie/draw/no-result |
| `result_summary` | `VARCHAR(255)` | Human-readable result |
| `source` | `VARCHAR(32)` | `MANUAL`, `CRICSHEET_REPLAY`, `CRICSHEET_ARCHIVE` |
| `external_match_id` | `VARCHAR(120)` | Source filename / external ID |
| `cricsheet_match_id` | `VARCHAR(120)` | Source match identifier if available |
| `payload_sha256` | `VARCHAR(64)` | SHA-256 digest of normalized Cricsheet payload for duplicate detection |
| `canonical_archive` | `BOOLEAN` | `NOT NULL DEFAULT TRUE`; only canonical archive matches feed historical analytics to prevent double-counting |
| `days_scheduled` | `INTEGER` | Optional Test scheduled days (e.g., 5) |
| `created_at` / `updated_at` | `TIMESTAMPTZ` | `NOT NULL` |

### `innings`
| Column | Type | Constraints / Notes |
|---|---|---|
| `id` | `UUID` | Primary key |
| `match_id` | `UUID` | FK -> `matches(id)` `ON DELETE CASCADE` |
| `innings_number` | `INTEGER` | `CHECK (innings_number BETWEEN 1 AND 4)` |
| `batting_team` | `VARCHAR(120)` | `NOT NULL` |
| `bowling_team` | `VARCHAR(120)` | `NOT NULL` |
| `declared` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `forfeited` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `follow_on` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `target_runs` | `INTEGER` | Nullable target set for chase innings |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

### `players` & `player_aliases`
| Table | Column | Type | Notes |
|---|---|---|---|
| `players` | `id` | `UUID` | Primary key |
| `players` | `cricsheet_person_id` | `VARCHAR(64)` | `UNIQUE`, Cricsheet `info.registry.people` ID |
| `players` | `canonical_name` | `VARCHAR(120)` | `NOT NULL` |
| `players` | `display_name` | `VARCHAR(120)` | `NOT NULL` |
| `players` | `normalized_name` | `VARCHAR(120)` | `NOT NULL`, indexed |
| `player_aliases` | `id` | `UUID` | Primary key |
| `player_aliases` | `player_id` | `UUID` | FK -> `players(id)` `ON DELETE CASCADE` |
| `player_aliases` | `alias_name` | `VARCHAR(120)` | `NOT NULL` |
| `player_aliases` | `normalized_alias` | `VARCHAR(120)` | `NOT NULL`, indexed (`UNIQUE (player_id, normalized_alias)`) |

### `ball_events`
Stores every persisted delivery (manual or Cricsheet) with full identity, extras breakdown, and wicket details:
- Core: `id`, `idempotency_key`, `match_id`, `innings_number (1..4)`, `event_sequence`, `over_number`, `ball_number`
- Participants: `batter`, `non_striker`, `bowler`, `batter_player_id`, `non_striker_player_id`, `bowler_player_id`, `dismissed_player_id`
- Scoring: `batter_runs (0..6)`, `extras`, `extra_type`, `total_runs`, `legal_delivery`, `wides_runs`, `noballs_runs`, `byes_runs`, `legbyes_runs`, `penalty_runs`
- Dismissal: `wicket`, `dismissal_type`, `dismissed_batter`, `next_batter`, `fielder_names`
- Indexes: `(match_id)`, `(match_id, innings_number, event_sequence)`, `(batter, bowler)`, `(batter_player_id, bowler_player_id)`, `(bowler)`, `(match_id, innings_number, over_number)`

### `player_matchup_stats` (Per-Match Batter-vs-Bowler Rollup)
| Column | Type | Notes |
|---|---|---|
| `id` | `UUID` | Primary key |
| `match_id` | `UUID` | FK -> `matches(id)` `ON DELETE CASCADE` |
| `innings_number` | `INTEGER` | `1..4` |
| `batter_player_id` | `UUID` | Nullable FK -> `players(id)` |
| `bowler_player_id` | `UUID` | Nullable FK -> `players(id)` |
| `batter_name` / `bowler_name` | `VARCHAR(120)` | Observed delivery names |
| `batter_runs` | `INTEGER` | Runs off the bat only |
| `legal_balls` | `INTEGER` | Deliveries excluding wides and no-balls |
| `balls_faced` | `INTEGER` | Deliveries excluding wides (includes no-balls per cricket law) |
| `dot_balls` | `INTEGER` | Non-wide deliveries with `batter_runs = 0` |
| `fours` / `sixes` | `INTEGER` | Boundary counts (`batter_runs == 4`, `== 6`) |
| `dismissals` | `INTEGER` | **Bowler-credited** dismissals of `batter_name` (`BOWLED`, `CAUGHT`, `LBW`, `STUMPED`, `HIT_WICKET`) |
| `non_bowler_dismissals` | `INTEGER` | Run-outs / retired out while facing this bowler |
| `dismissal_types_json` | `TEXT` | JSON map of dismissal type counts |

### `historical_tactical_events`
Captures factual over-boundary tactical snapshots & outcomes from canonical historical matches:
- Match context: `match_id`, `format`, `competition`, `season`, `match_date`, `innings_number`, `over_number`, `batting_team`, `bowling_team`, `final_result`, `chasing_won`
- Pre-over situation: `pre_runs`, `pre_wickets`, `legal_balls_elapsed`, `overs_remaining`, `target_runs`, `runs_required`, `required_run_rate`, `match_phase`
- Tactical decision facts: `decision_category`, `bowler_chosen`, `bowler_overs_prior`, `bowler_economy_prior`, `striker_name`, `non_striker_name`, `available_bowlers_json`, `subsequent_allocation_json`, `pre_window_summary`, `over_runs_conceded`, `over_wickets_taken`, `post_window_runs`, `post_window_wickets`, `evidence_summary`, `missing_data_notes`, `confidence`

---

## 2. Cricket & Statistical Metric Definitions

- **Overs (`Overs.format()`):** Exact integer legal balls (`legalBalls / 6 + "." + legalBalls % 6`), never floating point.
- **Batter Balls Faced vs Legal Deliveries:**
  - `ballsFaced`: Deliveries where `extra_type != WIDE` (matches official ICC/Cricsheet batting ball count, since no-balls are faced by the batter).
  - `legalBalls`: Deliveries where `extra_type IN (NONE, BYE, LEG_BYE)` (bowler legal ball count).
- **Batter-vs-Bowler Strike Rate:** `ballsFaced > 0 ? (batterRuns * 100.0) / ballsFaced : 0.0`.
- **Batter-vs-Bowler Dot-Ball Percentage:** `(dotBalls * 100.0) / ballsFaced` where `dotBalls` counts non-wide balls with `batterRuns == 0`.
- **Bowler Dismissal Credit:** Only `BOWLED`, `CAUGHT`, `LBW`, `STUMPED`, and `HIT_WICKET` where `dismissedBatter == batter` are counted as bowler dismissals in H2H stats; `RUN_OUT`, `RETIRED_HURT`, `RETIRED_OUT`, etc., are tracked separately and never inflate bowler wickets.
- **Average Runs per Dismissal:** `dismissals > 0 ? batterRuns / (double) dismissals : null`. Explicitly displayed as N/A when `dismissals == 0` in observed data, distinguishing it from `ballsFaced == 0` ("No historical data available").
- **Brier Score:** \(\frac{1}{N}\sum_{i=1}^{N}(p_i - y_i)^2\), lower is better (0.25 = uninformative 50/50 baseline).
- **Log Loss:** \(-\frac{1}{N}\sum_{i=1}^{N}[y_i \ln(\hat{p}_i) + (1 - y_i)\ln(1 - \hat{p}_i)]\) with \(\hat{p}_i \in [10^{-6}, 1 - 10^{-6}]\).
- **Expected Calibration Error (ECE):** Weighted average of `|meanPredictedProb - actualWinRate|` across decile probability bins.
