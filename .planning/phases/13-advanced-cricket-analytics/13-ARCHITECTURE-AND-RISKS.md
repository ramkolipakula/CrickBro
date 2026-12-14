# Phase 13 Architecture & Risks — Advanced Cricket Analytics (`Stage 3.3`)

**Date:** 2026-12-14  
**Baseline HEAD:** `badbd6cb449ee57eab0d69a0a2b6556f31caf870` (`Phase 12 Complete`)  
**Status:** Planning Only (Zero implementation performed)

---

## 1. Existing Implementation Discovered

### Backend
- **Match Phase Definitions:** [TacticalConstants.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/historical/TacticalConstants.java) defines `MatchPhase` (`POWERPLAY`, `MIDDLE`, `DEATH`, `NEW_BALL`, `MIDDLE_OVERS`, `SECOND_NEW_BALL`, `TEST_FOURTH_INNINGS`).
- **Venue Schema & Preview:** `V6__stage2_canonical_expansion.sql` defines `venues (id, name, normalized_name, city, country)` and `matches (venue_id, toss_winner_team, toss_decision)` with `idx_matches_venue_id`. [MatchPreviewService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/discovery/MatchPreviewService.java#L261-L290) computes only a lightweight `VenuePreviewDto` using comma-stripped prefix matching.
- **Partnerships:** [BallInsightService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/BallInsightService.java#L240-L271) has a private single-match `extractPartnerships(...)` helper, but:
  - Does not detect `RETIRED_HURT` pair changes when `isWicket == false`.
  - Falls back to `"Next Batter"` when `next_batter` is `NULL` (common in Cricsheet archive rows).
  - Has no archive-wide partnership queries (highest partnerships, wicket-wise averages, batter combination comparisons).
- **Model Calibration & ML Registry:** `V7__stage2_ml_registry_and_predictions.sql` defines `ml_model_versions`, `ml_evaluations`, and `ml_predictions`. [IntelligenceController.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java#L84-L104) already exposes `/api/intelligence/win-probability/evaluation`, `/api/intelligence/win-probability/evaluate`, and `/api/intelligence/ml/evaluations` backed by [WinProbabilityEvaluator.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/WinProbabilityEvaluator.java) and [MlPredictionPersistenceService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/MlPredictionPersistenceService.java).
- **Security & RLS:** [SecurityConfig.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/security/SecurityConfig.java#L78-L88) permits `GET` on `/api/matches/**`, `/api/live-matches/**`, `/api/historical/**`, `/api/discovery/**`, `/api/intelligence/win-probability/evaluation`, and `/api/intelligence/ml/evaluations`.

### Schema Gaps Confirmed in `V1`–`V9`
1. **No bowling style metadata:** `players` and `ball_events` have no `bowling_style` / `bowler_type` column, so pace-vs-spin splits cannot be computed without fabricating guesses.
2. **No Test session/day metadata:** `ball_events` has no `day_number` or `session_number` column (`matches` only has `days_scheduled`), so Test session/day splits cannot be computed without inventing boundaries.

---

## 2. Migration Decision & Justification

**Decision:** **Zero new Flyway migrations (`V1`–`V9` preserved untouched).**

**Justification:**
- All core Phase 13 analytics (limited-overs & Test-over phases, exact venue intelligence, toss/chase splits, single-match & archive partnerships, and `V7` `ml_predictions` / `ml_evaluations` calibration) can be served cleanly using existing `V1`–`V9` tables and indexes (`idx_matches_venue_id`, `idx_matches_canonical`, `idx_ball_events_match_innings_seq`, `idx_ml_predictions_match`, `idx_ml_evaluations_model_format`).
- Missing metadata (`bowling_style` pace/spin and Test `day_number`/`session_number`) is surfaced honestly via explicit capability flags (`paceVsSpinAvailable: false`, `sessionAnalyticsAvailable: false`) and `INSUFFICIENT_DATA` / `NOT_STORED_IN_SCHEMA` notes instead of adding unapproved migrations or fabricating data.

---

## 3. Security, Performance & Correctness Risks

| Risk | Mitigation |
|---|---|
| **Private / Manual match leakage** | Every archive query (phases, partnerships, venues, calibration) enforces `m.canonical_archive = TRUE AND m.visibility = 'PUBLIC' AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'`; match-level `/api/matches/{matchId}/phases` & `/partnerships` enforce `MatchService` owner/public visibility + `V9` RLS (`crickbro_app` `NOBYPASSRLS`). |
| **Unbounded archive `ball_events` scans** | Archive phase/partnership SQL CTEs require bounded match selection (`format`/`season`/`team`/`player` or capped recent match window + `LIMIT`), never loading full `ball_events` into Java memory. |
| **Substring venue mixing & small-sample claims** | Exact resolution on `venues.id` (UUID) or `LOWER(TRIM(venues.normalized_name))` / `LOWER(TRIM(venues.name))` only; multiple matches return `AMBIGUOUS`. `5` decided matches is an early descriptive threshold only; stronger comparative/tendency claims require `>= 15` decided matches. |
| **Calibration sample mixing & leakage** | Persisted `ml_predictions` / `ml_evaluations` are strictly separated from optional `WinProbabilityEvaluator` heuristic backtests (never blended). Calibration evaluates chronologically & match-grouped over `PUBLIC` canonical matches only, with `INSUFFICIENT_DATA` below `5` matches / `25` snapshots. |
| **Partnership edge cases** | Separate `(match_id, innings_number, is_super_over, super_over_round)` partitions ordered by `event_sequence`; handle `RETIRED_HURT` pair transitions, `RETIRED_OUT` wickets, striker/non-striker run-outs, incoming batter inference from next delivery (never fabricating `"Next Batter"`), and extras. |
| **Synthetic ML predictions** | `crickbro.ml.enabled` stays `false`; `ml_predictions` / `ml_evaluations` with 0 rows return `INSUFFICIENT_DATA` without synthetic rows. |
