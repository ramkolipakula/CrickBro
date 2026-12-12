# CrickBro

## What This Is

CrickBro is a multi-platform cricket analytics and fan engagement platform built around a Flutter mobile/web/desktop client, a Spring Boot 3.4.3 backend API, Supabase PostgreSQL persistence with Flyway migrations (`V1`–`V8`), and a dedicated Python/FastAPI ML service orchestrated behind Spring Boot. The platform supports live telemetry, local/Cricsheet ball-by-ball scoring and replay, deterministic cricket engine rules (`T20`, `ODI`, `TEST`, Super Overs), tactical intelligence, batter-vs-bowler archive matchups, grounded AI companion chat, and Win Probability intelligence.

## Core Value

Every cricket match score, analytical statistic, tactical insight, and prediction surfaced to users must be backed by verified domain rules, honest error states, strict user-level security boundaries, and reproducible empirical data — never fabricated or silently masked behind demo fixtures.

## Requirements

### Validated

- ✓ Deterministic limited-overs (`T20`, `ODI`) and `TEST` cricket rules engine (`MatchEngine`) with immutable state replay — Stage 1 (`d85dfe7`)
- ✓ Idempotent local match scoring and replay with PostgreSQL `PESSIMISTIC_WRITE` row locking — Stage 1 (`MatchService`, `ReplayService`)
- ✓ Live CricketData.org adapter (`CricketDataOrgProvider`, `CricketDataCacheService`) with rate-limit cache preservation and `?apikey=` secret redaction — Stage 1 + Stage 1.5
- ✓ Stage 1.5 Stabilization & Security Foundation (Phases 1–5): bounded queries, `@Valid` DTO bounds, Spring Security OAuth2 Resource Server (Supabase JWT `ES256`/`RS256` JWKS + local HS256), Flyway `V5` `NOBYPASSRLS` (`crickbro_app`) transaction-local RLS, truthful Flutter error/session/parser integration, and CI exit gate
- ✓ Stage 2 Canonical Data & ML Intelligence (Phases 6–9, **CONDITIONAL PASS** per `stage2_audit_report.md` at `daeae4b`): Flyway `V6`–`V8` (`teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, `ingestion_jobs`, `ml_model_versions`, `ml_evaluations`, `ml_predictions`, RLS hardening), Super Over persistence, Python `ml/` causal pipeline & FastAPI inference, Spring Boot `MlInferenceClient` circuit breaker, and honest Flutter ML UI (`91/91` backend, `10/10` Python ML, `30/30` Flutter)

- ✓ Stage 3 Phase 10 (`10-01`, `10-02`): Backend `MatchPreviewService` (`GET /api/matches/{id}/preview`, `GET /api/live-matches/{id}/preview` with `PUBLIC`/`canonical_archive` RLS isolation), Flutter local match creation, ball-by-ball scoring with `X-Idempotency-Key`, Test controls, replay control bar, Tactical Precedents UI, truthful `MatchPreviewScreen`, and honest `WagonWheelAndShotMap` guards

### Active (Stage 3 — Complete Cricket Analytics Product, Phases 10–15)

- [x] **Phase 10 — Interactive Match Centre, Local Scoring & Truthful Preview:** Wire Flutter local match creation, ball-by-ball scoring, Test match controls, replay playback controls, tactical precedents UI, and real backend-driven `MatchPreviewScreen` (replacing hardcoded form/outlook).
- [ ] **Phase 11 — Historical Cricket Explorer & In-App Cricsheet Ingestion:** Add paginated, multi-filter historical match search (`GET /api/historical/matches`) and dataset coverage APIs (`GET /api/historical/datasets`) with Flutter Match Explorer & authenticated Cricsheet `.json`/`.zip` upload UI.
- [ ] **Phase 12 — Player & Team Intelligence, Matchups & Series Hub:** Add format/season-segmented player & team stats, Player/Team comparison APIs & UI, real `SeriesHub` & `PointsTable` backed by `V6` `competitions`/`seasons`/`matches`, Batter-vs-Bowler Matchup Explorer UI, and fix `PlayerProfileScreen` offline sample fallback.
- [ ] **Phase 13 — Advanced Cricket Analytics:** Add Powerplay/Middle/Death phase-wise analytics, `V6` venue analytics, partnership & scoring-pattern breakdowns, and Flutter Model Calibration & Evaluation dashboard.
- [ ] **Phase 14 — Grounded AI Assistant & Personalized UX:** Expand `GROUNDED_ENGINE` AI routing to player/team/venue/historical-match queries with source citations; remove/gate mocked voice buttons; add `V9` persisted saved matches, saved players, and user notifications with personalized Home dashboard & searchable Settings favorites.
- [ ] **Phase 15 — Production Readiness & Stage 3 Exit Gate:** Add rate limiting, query timeout guardrails, cross-stack health/observability, deployment & backup/recovery runbooks, live Supabase preflight verification scripts, and full cross-stack regression + RLS gate.

### Stage 2 Operational Prerequisites (External — Remain Pending)

- [ ] Live remote Supabase verification (`crickbro_app`, `crickbro_ml_ro`, JWKS `ES256`/`RS256`, pooling mode `5432` vs `6543`)
- [ ] Real Cricsheet archive bulk ingestion
- [ ] Real Win Probability ML model training & promotion beating Stage 1 heuristic (`crickbro.ml.enabled` remains `false` until met)

### Out of Scope / Deferred (P2–P3)

- **Bowling Allocation ML Model Training (P2)** — Gated on Stage 2 Win Probability model promotion.
- **Optional External LLM Synthesis Layer (P2)** — Only after expanded `GROUNDED_ENGINE` is verified; must remain strictly grounded in backend telemetry.
- **Push Notifications FCM/APNs & Multi-Step Onboarding Wizard (P3)** — Deferred beyond Stage 3 MVP.
- **Real Reels Video CDN & LiveKit/WebRTC Fan Connect Media Transport (P3)** — Existing screens remain cleanly labeled as Demo Preview without blocking Stage 3 analytics.

## Context

- Audited Stage 2 baseline (`stage2_audit_report.md`, `daeae4b`, 2026-12-12): `91/91` Spring Boot tests (`mvnw clean verify` on EmbeddedPostgres 14.15), `10/10` Python ML `pytest`, `30/30` Flutter tests + `flutter build web` pass.
- Code inspection confirmed several Stage 1/2 UI screens remain partially wired or hardcoded (`SeriesHubScreen`, `PointsTableScreen`, `MatchPreviewScreen`, `PlayerProfileScreen` catch fallback, `AiChatScreen` voice mock buttons) and several existing backend APIs (`POST /api/matches`, `POST /api/matches/{id}/events`, `/api/replays/**`, `/api/historical/import/batch`, `/tactical-precedents`, `/api/intelligence/win-probability/evaluation`, `/api/intelligence/ml/evaluations`) lack Flutter UI wiring.

## Constraints

- **Stack Preservation**: Keep Flutter frontend, Spring Boot 3.4.3 backend, Supabase PostgreSQL (`V1`–`V8` immutable; Stage 3 uses additive `V9__...` only), and Python/FastAPI ML service.
- **Authoritative Engine**: Stage 1 `MatchEngine` deterministic cricket calculations remain authoritative; never replace or destabilize them.
- **Honest ML & Data**: ML must never fabricate predictions when data is insufficient; `crickbro.ml.enabled` remains `false` during Stage 3 planning/development; heuristic intelligence is used when production ML is unavailable; Python ML never writes directly to canonical cricket tables.
- **Security & RLS**: User-level security and `NOBYPASSRLS` PostgreSQL RLS (`crickbro_app`) remain enforced on all user-owned and private match tables.
- **Traceability**: All statistics must have traceable data sources; historical and live data must be clearly distinguished; Flutter must handle loading, empty, error, and unavailable states.
- **Git & Files**: Leave `frontend design/` completely untouched; `commit_docs: false` in `.planning/config.json`.

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| Preserve Stage 1–2 history & continue phase numbering at Phase 10 | Maintains full GSD audit trail and `V1`–`V8` migration continuity | Active |
| Prioritize working end-to-end cricket analytics (Phases 10–12 + 15 as MVP) over external LLM/video media | Delivers immediate user value using existing engine & `V6` schema without external blockers | Active |
| Replace hardcoded `SeriesHub`, `PointsTable`, and `MatchPreview` with real `V6` aggregations + honest empty states | Eliminates fabricated stats and aligns with Core Value | Active |
| Keep `crickbro.ml.enabled=false` during Stage 3 planning & dev | Respects Stage 2 Conditional Pass operational prerequisites | Active |

## Evolution

This document evolves at phase transitions and milestone boundaries.

**After each phase transition** (via `/gsd-transition`):
1. Requirements invalidated? → Move to Out of Scope with reason
2. Requirements validated? → Move to Validated with phase reference
3. New requirements emerged? → Add to Active
4. Decisions to log? → Add to Key Decisions
5. "What This Is" still accurate? → Update if drifted

**After each milestone** (via `/gsd-complete-milestone`):
1. Full review of all sections
2. Core Value check — still the right priority?
3. Audit Out of Scope — reasons still valid?
4. Update Context with current state

---
*Last updated: 2026-12-12 after Stage 3 Master Planning & Product Architecture*
