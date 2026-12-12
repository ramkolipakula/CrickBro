# Phase 12 Architecture, Dependencies, Risk Register & Design Decisions

**Phase:** `12 — Player & Team Intelligence, Matchups & Series Hub` (`Stage 3.2`)
**Baseline HEAD:** `2fd582406ba41d7e8ec15e35592fbe9904366e4e` (`Phase 11 Complete`)
**Database Schema:** `V1`–`V9` preserved untouched (**0 new Flyway migrations**)
**ML Guardrail:** `crickbro.ml.enabled` remains `false`; no new Python ML dependencies
**Domain Invariant:** Stage 1 `MatchEngine` (`backend/src/main/java/com/crickbro/domain/`) remains **100% untouched**

---

## 1. Existing Infrastructure Reused (Verified in Source)

| Layer | Existing Asset | How Phase 12 Reuses It |
|---|---|---|
| **Database (`V1`–`V9`)** | `matches`, `innings`, `ball_events`, `players`, `player_aliases`, `player_matchup_stats`, `teams`, `venues`, `competitions`, `seasons`; `V4` indexes (`idx_ball_events_lower_batter`, `idx_ball_events_lower_bowler`, `idx_ball_events_lower_dismissed_batter`, `idx_matches_canonical_date_created`); `V6` FK indexes (`idx_matches_team_a_id`, `idx_matches_team_b_id`, `idx_matches_competition_id`, `idx_matches_season_id`); `V9` visibility-first RLS + `crickbro_app` (`NOBYPASSRLS`) | Zero new migrations; all Phase 12 analytics read existing tables/indexes under `V9` RLS. |
| **Domain Constants** | `MatchFormat`, `MatchOutcomeType`, `DismissalType.countsAsTeamWicket()`, `DismissalType.creditsBowler()` | Reused identically for unbeaten/average calculations, bowler-credited wickets, and NRR format eligibility. |
| **Identity & Matchups** | `PlayerDirectoryService` (`resolvePlayer`, `searchPlayers`, `normalizeName`), `PlayerMatchupService` (`analyzeMatchup`, `summarizeActivePair`, `getArchiveFacets`, `CRICSHEET_ATTRIBUTION`), `HistoricalController` (`/api/historical/matchups`, `/api/historical/players`, `/api/historical/facets`) | Reused directly for player disambiguation, matchup explorer, comparison H2H, and autocomplete pickers. |
| **Security & Guardrails** | `SecurityConfig` (`GET /api/discovery/**` & `GET /api/historical/**` permitAll), `HistoricalRateLimiter` (`checkBrowseAllowed`), `GlobalExceptionHandler`, `PaginationHeaders` | All new public analytics enforce `canonical_archive = TRUE AND visibility = 'PUBLIC' AND UPPER(COALESCE(source, '')) <> 'MANUAL'`, `@Size`/`@Min`/`@Max` bounds, and `429` browse rate limiting. |
| **Flutter Shell & UI** | `CrickTheme` / `CrickColors` / `CrickSpacing` / `CrickTextStyles.tabularStyle`, `CrickCard`, `SegmentedTabs`, `StatusPill`, `TeamBadge`, `EmptyStateCard`, `LoadingSkeletonCard`, `CrickbroApiService`, `GoRouter` (`app_router.dart`) | Reused consistently across updated `PlayerProfileScreen`, `TeamProfileScreen`, `SeriesHubScreen`, `PointsTableScreen`, and new `MatchupExplorerScreen` & `ComparisonScreen`. |

---

## 2. Verified Gaps & Defects Fixed in Phase 12

1. **`PlayerProfileScreen` Silent Demo Fallback & Tab Bug (`INTEL-01`, `INTEL-02`):**
   - `frontend/lib/features/discovery/player_profile_screen.dart` lines 35–57 currently catch all errors (`catch (_)`) and populate `dataSource: 'OFFLINE_SAMPLE'`, masking `503` / network failures.
   - `PlayerProfileData` (`crickbro_api_service.dart` line 66) coerces nullable `average` (`null` when unbeaten) to `0.0`.
   - `SegmentedTabs` (`['Overview', 'Stats', 'Recent form']`) merges Tab 1 and Tab 2 into the same `else` branch.
   - `DiscoveryService.getPlayerProfile` loads full `List<BallEventEntity>` into Java memory (`findCanonicalDeliveriesForPlayer`) and lacks `byFormat` / `bySeason` breakdowns or ambiguous-candidate protection.
2. **`TeamProfileScreen` Hardcoded Form Fallback & Unscoped Team Query (`INTEL-02`):**
   - `frontend/lib/features/discovery/team_profile_screen.dart` lines 118–120 render hardcoded `['W', 'W', 'L', 'W', 'W']` whenever `data.recentForm.isEmpty`, and line 85 labels empty teams `'Sample Team Summary'`.
   - `DiscoveryService.getTeamProfile` currently uses `LIKE '%team%'` on `findVisibleByTeamKeywordOrderByCreatedAtDesc(..., PageRequest.of(0, 50))` without `canonical_archive = TRUE AND source <> 'MANUAL'` enforcement, and lacks `byFormat`, `bySeason`, bat-first/chase splits, or top performers.
3. **Missing Matchup Explorer UI & Endpoint Hardening (`INTEL-03`):**
   - Backend `GET /api/historical/matchups` already exists in `HistoricalController` / `PlayerMatchupService`, but lacks `@Size` validation bounds, `fromDate <= toDate` check, and `HistoricalRateLimiter` enforcement.
   - Flutter `CrickbroApiService.fetchMatchup` only passes `batter`, `bowler`, `format` (dropping `competition`, `season`, `fromDate`, `toDate`), `PlayerMatchupReportModel` drops `formatBreakdown`, `dismissalTypes`, `averageRunsPerDismissal`, `ambiguous*Candidates`, and `matchHistory`, and there is no `MatchupExplorerScreen`.
4. **Missing Player & Team Comparison (`INTEL-04`):**
   - Neither backend (`GET /api/discovery/compare/players`, `GET /api/discovery/compare/teams`) nor Flutter `ComparisonScreen` exists yet.
5. **100% Hardcoded `SeriesHubScreen` & `PointsTableScreen` (`INTEL-05`):**
   - `frontend/lib/features/discovery/series_hub_screen.dart` hardcodes `'Border-Gavaskar Trophy'`, `'1–0'`, `'Adelaide Oval · Oct 18'`, `'Virat Kohli 284'`, `'Jasprit Bumrah 11'`.
   - `frontend/lib/features/discovery/points_table_screen.dart` hardcodes `'ICC Champions Trophy'`, `_groupA`, `_groupB`.
   - Backend has no `GET /api/discovery/series` or `GET /api/discovery/series/{id}/standings` endpoints yet.

---

## 3. API Contracts Added / Extended

All Phase 12 endpoints are read-only `GET` endpoints under `/api/discovery/**` and `/api/historical/**`, rate-limited via `HistoricalRateLimiter.checkBrowseAllowed(...)`, and strictly enforcing:
`m.canonical_archive = TRUE AND m.visibility = 'PUBLIC' AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'`.

1. **`GET /api/discovery/players/{name}`** *(Extended, backwards-compatible)*
   - Optional query params: `format` (`@Size(max=16)`), `season` (`@Size(max=64)`).
   - Preserves all existing `PlayerProfileDto` JSON fields (`name`, `roleSummary`, `hasArchiveData`, `matches`, `runs`, `ballsFaced`, `average` [`null` when unbeaten], `strikeRate`, `fours`, `sixes`, `highestScore`, `wickets`, `bowlingEconomy`, `recentScores`, `dataSource`).
   - Adds: `resolvedPlayerId`, `canonicalName`, `cricsheetPersonId`, `status` (`READY` / `AMBIGUOUS` / `INSUFFICIENT_DATA`), `statusMessage`, `ambiguousCandidates`, `inningsBatted`, `notOuts`, `fifties`, `hundreds`, `bowlingInnings`, `bowlingBalls`, `runsConceded`, `bowlingAverage`, `bowlingStrikeRate`, `bestBowling`, `matchCount`, `byFormat` (`List<PlayerFormatStatsDto>`), `bySeason` (`List<PlayerSeasonStatsDto>`), `attribution`.
2. **`GET /api/discovery/teams/{name}`** *(Extended, backwards-compatible)*
   - Optional query params: `format` (`@Size(max=16)`), `season` (`@Size(max=64)`).
   - Preserves existing JSON fields (`name`, `shortName`, `wins`, `losses`, `noResult`, `recentForm`, `fixtures`, `hasArchiveData`).
   - Adds: `ties`, `draws`, `matchesPlayed`, `winPercentage`, `battingFirstMatches`, `battingFirstWins`, `chasingMatches`, `chasingWins`, `tossWins`, `byFormat`, `bySeason`, `topBatters`, `topBowlers`, `dataSource`, `status`, `statusMessage`, `attribution`.
3. **`GET /api/discovery/compare/players`** *(New)*
   - Params: `playerA` (`@NotBlank @Size(max=120)`), `playerB` (`@NotBlank @Size(max=120)`), `mode` (`ALL` | `BATTING` | `BOWLING`, `@Size(max=16)`), `format` (`@Size(max=16)`), `season` (`@Size(max=64)`).
   - Response: `PlayerComparisonDto` (`playerA`, `playerB`, `mode`, `formatFilter`, `seasonFilter`, `status`, `statusMessage`, `headToHeadMatchup`, `dataSource`, `attribution`).
4. **`GET /api/discovery/compare/teams`** *(New)*
   - Params: `teamA` (`@NotBlank @Size(max=120)`), `teamB` (`@NotBlank @Size(max=120)`), `format` (`@Size(max=16)`), `season` (`@Size(max=64)`).
   - Response: `TeamComparisonDto` (`teamA`, `teamB`, `headToHead`, `formatFilter`, `seasonFilter`, `recentMeetings`, `status`, `statusMessage`, `dataSource`, `attribution`).
5. **`GET /api/discovery/series`** *(New, Paginated)*
   - Params: `q` (`@Size(max=120)`), `format` (`@Size(max=16)`), `season` (`@Size(max=64)`), `page` (`@Min(0)`), `size` (`@Min(1) @Max(50)`).
   - Response: `List<SeriesSummaryDto>` with `X-Page`, `X-Size`, `X-Total-Elements`, `X-Total-Pages` headers.
6. **`GET /api/discovery/series/{seriesId}/standings`** *(New)*
   - Path param: `seriesId` (`UUID`); optional query param `season` (`@Size(max=64)`).
   - Response: `SeriesStandingsDto` (`series`, `standings` with `P/W/L/T/D/NR/NRR/Pts/recentForm`, `fixtures`, `topRunScorers`, `topWicketTakers`, `status`, `statusMessage`, `pointsSystemNote`, `attribution`), or `404` when unknown.
7. **`GET /api/historical/matchups`** *(Hardened)*
   - Adds `@NotBlank @Size(max=120)` on `batter`/`bowler`, `@Size` bounds on `format`/`competition`/`season`, `fromDate <= toDate` check, and `HistoricalRateLimiter.checkBrowseAllowed`.

---

## 4. Plan Dependency Map

```text
Phase 11 Complete (2fd5824)
  │
  ├──► Plan 12-01 (Wave 1): Backend Player/Team Career, Format/Season & Comparison Intelligence + Tests
  │
  └──► Plan 12-02 (Wave 1): Backend Series Hub, Points/NRR Standings & Matchup Hardening + Tests
         │
         ▼
       Plan 12-03 (Wave 2): Flutter Player/Team Profiles, Matchup Explorer & Comparison Screens + Tests
         │
         ▼
       Plan 12-04 (Wave 3): Flutter Series Hub, Points Table & Cross-Stack Regression Gate
```

---

## 5. SQL Optimization & N+1 Prevention Strategy

- **Zero full-table scans (`findAll`) & zero per-entity lazy loops:**
  - `DiscoveryService.getPlayerProfile`: single PostgreSQL CTE over `ball_events` (`b.is_super_over = FALSE`) joined with `matches` and `seasons` (`GROUP BY m.format, season_label`) computes career totals, `byFormat`, `bySeason`, `highestScore`, `fifties`, `hundreds`, and `bestBowling` in **1 SQL query** + 1 `LIMIT 5` query for `recentScores`.
  - `DiscoveryService.getTeamProfile`: **1 SQL query** for format/season W/L/T/D/NR + bat-first/chase/toss aggregates, **1 `LIMIT 10` SQL query** for recent form & fixtures, and **2 `LIMIT 5` SQL queries** for top batters/bowlers (`innings` + `ball_events`, `is_super_over = FALSE`).
  - `SeriesIntelligenceService.listSeries`: single paginated SQL aggregation grouped by `(competition_name, season_label)` with deterministic UUID (`UUID.nameUUIDFromBytes`) and `COUNT(*) OVER()` or count query.
  - `SeriesIntelligenceService.getSeriesStandings`: **1 SQL query** for series matches + **1 batched SQL query** for regulation innings totals (`is_super_over = FALSE`) across all matches in the series + **2 `LIMIT 5` SQL queries** for series top run-scorers & wicket-takers.
- **TargetedQueryPerformanceTest Compatibility:**
  - Updating `getTeamProfile` to enforce `canonical_archive = TRUE AND visibility = 'PUBLIC' AND source <> 'MANUAL'` means `TargetedQueryPerformanceTest.matchListAndDiscoveryQueriesAvoidUnboundedFullTableScans` (which previously asserted `getTeamProfile("India").wins() == 1` against a `MANUAL` match) will be updated cleanly to seed a canonical `CRICSHEET` `PUBLIC` match for `getTeamProfile("India")` while keeping `manualPublic` for `matchService.listMatches()` and `discoveryService.search("India")`.

---

## 6. Risk Register

| ID | Risk | Impact | Mitigation |
|---|---|---|---|
| **R12-01** | `MANUAL` or `PRIVATE` user matches leaking into public Player/Team/Comparison/Series stats | Critical | Mandatory SQL predicate `m.canonical_archive = TRUE AND m.visibility = 'PUBLIC' AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'` on every public intelligence query, verified by `M-04` 4-combination + `crickbro_app` `NOBYPASSRLS` tests. |
| **R12-02** | Ambiguous player names (e.g., `"Kohli"`, `"Sharma"`) silently merging two players' stats | High | Check `PlayerDirectoryService.resolvePlayer` ambiguity first; when `ambiguousCandidates.size() > 1`, return `status = "AMBIGUOUS"` + candidate list instead of substring-blending stats. |
| **R12-03** | Substring team matching (`LIKE '%india%'`) blending `"India"` with `"India A"` or `"India Women"` | Medium | Use exact normalized team matching (`LOWER(TRIM(m.team_a)) = :teamLower OR LOWER(TRIM(m.team_b)) = :teamLower` or `teams.normalized_name`) instead of `%team%` wildcards. |
| **R12-04** | Incorrect NRR calculation (ignoring all-out full-quota rule, Test matches, or Super Overs) | High | Implement `SeriesStandingsCalculator` with ICC all-out denominator rule (`wickets >= 10` -> full `overs_per_innings * 6`), `is_super_over = FALSE` filtering, `NO_RESULT` exclusion, and `null` / `"N/A"` NRR for `TEST` series. |
| **R12-05** | `V6` normalized FKs (`competition_id`, `season_id`) null on legacy/direct-seeded canonical matches | Medium | Query via `LEFT JOIN competitions c ON m.competition_id = c.id LEFT JOIN seasons s ON m.season_id = s.id` with `COALESCE(NULLIF(TRIM(c.name), ''), NULLIF(TRIM(m.competition), ''))` so both `Cricsheet` FK-linked rows and direct `MatchEntity` rows work seamlessly. |
| **R12-06** | Unbeaten player average coerced to `0.0` or missing data masked as `0` | Medium | Keep `average`, `bowlingAverage`, `bowlingStrikeRate`, and `netRunRate` nullable (`Double` / `double?`), rendering `'—'` or `'N/A'` in Flutter alongside explicit `INSUFFICIENT_DATA` / `matchCount` labels. |
