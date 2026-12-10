# CrickBro

## What This Is

CrickBro is a multi-platform cricket analytics and fan engagement platform built around a Flutter mobile/web/desktop client, a Spring Boot 3.4.3 backend API, Supabase PostgreSQL persistence with Flyway migrations, and (in Stage 2+) dedicated Python machine learning services orchestrated behind Spring Boot. The platform supports live telemetry, local/Cricsheet ball-by-ball scoring and replay, tactical intelligence, batter-vs-bowler archive matchups, grounded AI companion chat, community reels, and fan watch/matchmaking workflows.

## Core Value

Every cricket match score, analytical statistic, tactical insight, and prediction surfaced to users must be backed by verified domain rules, honest error states, strict user-level security boundaries, and reproducible empirical data — never fabricated or silently masked behind demo fixtures.

## Requirements

### Validated

- ✓ Deterministic limited-overs (T20/ODI) and Test cricket rules engine (`MatchEngine`) with immutable state replay — Stage 1 (`d85dfe7`)
- ✓ Idempotent local match scoring and replay with PostgreSQL `PESSIMISTIC_WRITE` row locking — Stage 1 (`MatchService`, `ReplayService`)
- ✓ Flyway PostgreSQL schema (`V1`–`V4`) with Hibernate `ddl-auto: validate` and `open-in-view: false` — Stage 1 + uncommitted working tree
- ✓ Live CricketData.org adapter (`CricketDataOrgProvider`, `CricketDataCacheService`) with rate-limit cache preservation and `?apikey=` secret redaction — Stage 1 + uncommitted working tree
- ✓ Bounded canonical scenario search (`HistoricalScenarioService.search`) and canonical player ball-event queries (`DiscoveryService.getPlayerProfile`) — Stage 1 uncommitted hardening

### Active

- [ ] **Milestone Stage 1.5 — Stabilization & Security Foundation:** Clean Git baseline classification/packaging, elimination of backend tactical/stat/query/validation bugs, Spring Security + Supabase JWT auth + PostgreSQL `V5` RLS with transaction-local identity propagation under a `NOBYPASSRLS` runtime role, truthful Flutter error/session/parser integration, and cross-stack verification before Stage 2.

### Out of Scope (Deferred to Stage 2+ — Preserve Vision, Do Not Start in Stage 1.5)

- **Python ML Training & Inference Services** — Deferred to Stage 2 after SQL read models and canonical archive schema stabilization; Spring Boot will integrate with Python ML services cleanly.
- **Canonical Cricket Dimension Schema (`V6` teams, venues, competitions, seasons, squads, Super Overs, raw payload archive)** — Deferred to Stage 2; `V1`–`V4` preserved untouched and `V5` strictly scoped to auth/ownership/RLS.
- **Bulk Async Cricsheet Ingestion Workers** — Deferred to Stage 2 alongside `V6` ingestion job tracking.
- **External LLM Provider, LiveKit/WebRTC Media Server, Native STT/TTS, and Reel Video CDN** — Preserved in full product scope; screens remain intact with explicit Demo/Stage-2-Pending indicators and zero fake confirmations during Stage 1.5.

## Context

- Audited baseline (`docs/STAGE_1_ARCHITECTURE_AUDIT.md`, 2026-12-10): `67/67` backend JUnit tests pass on OpenJDK 17 (`EmbeddedPostgres 14.15` fallback), `18/18` Flutter tests pass (currently mocking HTTP `503`), and `flutter analyze --no-pub` reports `46` info-level `deprecated_member_use` notices against Flutter `3.50.2`'s premature `@Deprecated` marker on `package:flutter/material.dart` (`package:material_ui` is absent in the SDK).
- Pre-audit Stage 1 hardening work (`32` modified tracked files, `13` untracked entries) remains uncommitted on `HEAD d85dfe7` awaiting explicit commit grouping approval in Phase 1.

## Constraints

- **Product Scope**: Full CrickBro platform preserved (AI chat, tactical intelligence, replay, reels, personalization, streaming routes stay intact).
- **Database Migrations**: Flyway `V1`–`V4` immutable; Stage 1.5 schema additions use additive `V5__...` migration(s) only.
- **Security**: Authentication & tenant ownership foundational — Spring Security OAuth2 Resource Server verifies Supabase JWT `sub` (using the verified signing algorithm confirmed in pre-execution check Task A — `ES256`/`RS256` JWKS or configured verifier, `iss`, `aud = authenticated`); `user_profiles.id` IS the verified `sub` UUID (single canonical identity across `owner_user_id`, `created_by_user_id`, `reporter_user_id`, and `app.current_user_id`); shared canonical cricket records (`canonical_archive = true`, `PUBLIC` matches/players/matchups/tactical events) remain open without user ownership; new user-created matches and replay imports default to `PRIVATE` with explicit authenticated publishing; `PRIVATE` matches & their child tables (`innings`, `ball_events`, `replay_sessions`) plus all user-owned tables enforce service authorization + PostgreSQL RLS via pre-provisioned `NOBYPASSRLS` runtime role (`crickbro_app`); Swagger UI/OpenAPI endpoints disabled by default in production/Supabase profiles while preserved locally/dev.
- **Flutter SDK**: Do not replace `package:flutter/material.dart` with an unverified package and do not perform mass file edits solely to clear analyzer info notices.
- **Git & Files**: Leave `frontend design/` completely untouched. Require final exact file-by-file diff review before staging; never use broad staging commands (`git add .`, `-A`, `-u`); do not claim the working tree is clean while intentionally untouched changes remain.

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| Python-based ML services integrated with Spring Boot | Confirmed Stage 2+ ML architecture isolating Python training/inference behind Spring Boot orchestration | Pending Stage 2 |
| Complete CrickBro product scope preserved | Keep AI, social, replay, tactical intelligence, discovery, and streaming features intact; clearly label unbacked previews without fabricated success | Active |
| Auth Policy: Public Cricket Read + JWT Mutations/Private Ownership | Allows open cricket analytics discovery while securing every state mutation and personal record via verified `sub` | Active (Phase 3) |
| Supabase JWT OAuth2 Resource Server + Closed Schema + `NOBYPASSRLS` Postgres RLS | Prevents client PostgREST bypass while enforcing defense-in-depth `SET LOCAL` transaction RLS without blocking public canonical cricket tables | Active (Phase 3) |
| Stage 1.5 Native GSD Numbering (`Phase 1`–`Phase 5` under Milestone 1.5) | Matches GSD integer phase schema cleanly while mapping 1:1 to proposed `1.5.0`–`1.5.4` stages | Active |

---
*Last updated: 2026-12-10 after Stage 1 Architecture Audit & Stage 1.5 roadmap initialization*
