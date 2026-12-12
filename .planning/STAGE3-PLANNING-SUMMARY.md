# CrickBro Stage 3 — Master Planning Summary, Dependency Map, Risk Register & Verification Strategy

**Milestone:** `Stage 3 — Complete Cricket Analytics Product` (`v3.0`)
**Date:** 2026-12-12
**Baseline Commit:** `daeae4bf7ba30c4fa2cdf619f9d35f5c32c5d773` (`Stage 2 CONDITIONAL PASS`)
**Execution Status:** Planning Only — Zero application code, migrations, or production config modified.

---

## 1. Stage 3 Dependency Map

```text
Stage 2 Baseline (Phase 9, CONDITIONAL PASS, crickbro.ml.enabled=false)
  │
  ▼
Phase 10: Interactive Match Centre, Local Scoring & Truthful Preview [P0]
  │  (Unlocks Match Creation, Ball Scoring, Replay, Tactical Precedents, Real MatchPreview)
  ▼
Phase 11: Historical Cricket Explorer & In-App Cricsheet Ingestion [P0/P1]
  │  (Paginated V6 Match Search + Cricsheet Upload -> opens into Phase 10 MatchCentre)
  ▼
Phase 12: Player & Team Intelligence, Matchups & Series Hub [P0/P1]
  │  (Format/Season Splits, Matchup Explorer, Comparisons, Real V6 SeriesHub & PointsTable)
  ├──────────────────────────────────────────────┐
  ▼                                              ▼
Phase 13: Advanced Cricket Analytics [P1]      Phase 14: Grounded AI & Personalized UX [P1]
  │  (Phase/Venue/Partnership/Calibration UI)    │  (Expanded GROUNDED_ENGINE + V9 Saved/Notifs)
  └──────────────────────┬───────────────────────┘
                         ▼
Phase 15: Production Readiness, Observability & Stage 3 Verification Gate [P0/P1]
  (Rate Limiting, Query Timeouts, Live Supabase Preflight, Runbooks, Full Cross-Stack Gate)
```

### Database Migration Dependency Chain
- **`V1`–`V8`:** Strictly immutable (verified in Stage 2).
- **`V9__stage3_user_saved_and_notifications.sql` (Phase 14):** Additive only (`saved_matches`, `saved_players`, `user_notifications`), `owner_user_id UUID NOT NULL REFERENCES user_profiles(id) ON DELETE CASCADE`, `GRANT` to `crickbro_app`, `ENABLE` + `FORCE ROW LEVEL SECURITY`.

---

## 2. Prioritized Feature Backlog (P0 / P1 / P2 / P3)

| Priority | Scope | Phase(s) | Included in Stage 3? | Rationale |
|---|---|---|---|---|
| **P0** | Local Match Creation, Ball Scoring, Test Controls, Replay Controls, Tactical Precedents, Real `MatchPreviewScreen` | Phase 10 | **Yes (MVP)** | Backend APIs already exist; unlocks core interactive cricket product and removes hardcoded preview fixtures. |
| **P0** | Paginated Historical Match Browser (`GET /api/historical/matches`) + `ArchiveExplorerScreen` Match Browser | Phase 11 | **Yes (MVP)** | Unlocks `V6` canonical archive (`teams`, `venues`, `competitions`, `seasons`, Super Overs). |
| **P0** | Fix `PlayerProfileScreen` error state, Format/Season Player & Team splits, Batter-vs-Bowler Matchup Explorer UI | Phase 12 | **Yes (MVP)** | Eliminates remaining silent fallback and delivers core player/team analytics. |
| **P0** | Rate limiting, query timeouts, cross-stack health/correlation, Live Supabase Preflight, Stage 3 Exit Gate | Phase 15 | **Yes (MVP)** | Required for safe production deployment and Stage 2 operational readiness. |
| **P1** | In-app Cricsheet `.json`/`.zip` upload & dataset status UI (`GET /api/historical/datasets`) | Phase 11 | **Yes** | Enables operators to populate/inspect canonical archive without raw curl commands. |
| **P1** | Player/Team Comparisons + Real `SeriesHubScreen` & `PointsTableScreen` (`V6` `competitions`/`seasons`) | Phase 12 | **Yes** | Replaces 100% hardcoded `'Border-Gavaskar Trophy'` / `'ICC Champions Trophy'` screens. |
| **P1** | Phase-wise (`POWERPLAY`/`MIDDLE`/`DEATH`), Venue, Partnership, and Model Calibration UI | Phase 13 | **Yes** | Surfaces deep cricket intelligence and honest `crickbro.ml.enabled=false` calibration metrics. |
| **P1** | Expanded `GROUNDED_ENGINE` AI routing + remove mocked voice buttons + `V9` Saved Matches/Players/Notifications + Personalized Home | Phase 14 | **Yes** | Makes AI assistant genuinely grounded across entities and persists user engagement under RLS. |
| **P2** | Bowling Allocation ML Model Training & Promotion | Deferred | **No (Gated)** | Explicitly gated on Stage 2 Win Probability model promotion against real Cricsheet archive. |
| **P2** | Optional External LLM Synthesis Layer | Deferred | **No** | Not needed for core analytics; must never delay P0/P1 or risk fabricated stats. |
| **P3** | FCM/APNs Push Notifications & Multi-step Onboarding Wizard | Deferred | **No** | Future UX enhancement beyond Stage 3. |
| **P3** | Real Reels Video CDN & LiveKit/WebRTC Fan Connect Media Transport | Deferred | **No** | External infra/media scope; existing Demo Preview indicators remain honest. |

---

## 3. Risk Register

| ID | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| **RSK-01** | Heavy archive aggregations (format/season/venue/standings) cause slow SQL queries or OOM on large Cricsheet datasets | Medium | High | Enforce indexed SQL aggregations (never full-table `ball_events` memory loads), pagination (`X-Page`/`X-Size`), and JPA query timeouts (Phase 15). |
| **RSK-02** | `PRIVATE` user matches leak into public player/team/series/venue aggregations | Medium | High | Every public aggregation query explicitly filters `(canonical_archive = true OR visibility = 'PUBLIC')`, verified by two-user `NOBYPASSRLS` integration tests. |
| **RSK-03** | Stage 1 `MatchEngine` or `V1`–`V8` migrations accidentally altered during Stage 3 | Low | Critical | Keep `MatchEngine` and `V1`–`V8` untouched; run full Stage 1/1.5/2 regression suite (`mvnw clean verify`) on every phase. |
| **RSK-04** | UI displays fabricated numbers when archive has 0 matches (e.g. `MatchPreview`, `SeriesHub`, `PointsTable`) | Medium | High | Enforce `hasArchiveData` / `INSUFFICIENT_DATA` / empty-state contracts in DTOs and Flutter widget tests. |
| **RSK-05** | `crickbro.ml.enabled` prematurely enabled before live Cricsheet ingestion & Win Probability model promotion | Low | Critical | Keep `crickbro.ml.enabled=false` in config and verify in Phase 15 exit gate. |

---

## 4. Cross-Stack Testing & Verification Strategy

1. **Backend (`backend/`):** `.\mvnw.cmd clean verify` — JUnit 5 unit tests, Spring Boot integration tests against EmbeddedPostgres 14.15 (`V1`–`V9` Flyway + `NOBYPASSRLS` `crickbro_app` two-user isolation), contract tests, and JaCoCo coverage.
2. **Python ML (`ml/`):** `py -m pytest -v` — Leakage, threshold, and FastAPI inference contract tests remain green (no training/promotion changes in Stage 3).
3. **Flutter (`frontend/`):** `flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub`, `flutter test --coverage --no-pub` (widget tests for `200`, `INSUFFICIENT_DATA`, `401`, `429`, `503`), and `flutter build web --no-pub`.
4. **CI Parity:** `.github/workflows/ci.yml` executes `ml`, `backend`, and `frontend` jobs cleanly on every PR/push.
