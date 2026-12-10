---
gsd_state_version: '1.0'
status: planning
progress:
  total_phases: 5
  completed_phases: 0
  total_plans: 9
  completed_plans: 0
  percent: 0
---
# Project State

## Project Reference

See: .planning/PROJECT.md (updated 2026-12-10)

**Core value:** Every cricket match score, analytical statistic, tactical insight, and prediction surfaced to users must be backed by verified domain rules, honest error states, strict user-level security boundaries, and reproducible empirical data.
**Current focus:** Stage 1.5 — Stabilization & Security Foundation (awaiting plan & git-baseline approval before Phase 1 execution)

## Current Position

Phase: 1 of 5 (GSD Baseline & Packaging Hygiene)
Plan: 0 of 1 in current phase
Status: Awaiting user approval of Stage 1.5 plans and proposed Git baseline commit grouping
Last activity: 2026-12-10 — Initialized Stage 1.5 GSD docs, requirements, roadmap, and phase plans from verified source inspection

Progress: [░░░░░░░░░░] 0%

## Performance Metrics

**Velocity:**
- Total plans completed: 0
- Average duration: -
- Total execution time: 0.0 hours

**By Phase:**

| Phase | Plans | Total | Avg/Plan |
|-------|-------|-------|----------|
| 1. GSD Baseline & Packaging Hygiene | 0/1 | - | - |
| 2. Backend Correctness & Queries | 0/2 | - | - |
| 3. Security Foundation & RLS | 0/2 | - | - |
| 4. Flutter Integration & Auth | 0/3 | - | - |
| 5. Cross-Stack Exit Gate | 0/1 | - | - |

## Accumulated Context

### Decisions

- [Stage 1.5 Plan]: Python ML services will integrate with Spring Boot in Stage 2+ (deferred from Stage 1.5).
- [Stage 1.5 Plan]: Full CrickBro product scope preserved; unbacked controls distinguish preview vs failure without fake confirmations.
- [Stage 1.5 Plan]: Auth policy approved as Option A (public canonical cricket read; JWT required for mutations and user-owned data; canonical matches remain shared).
- [Stage 1.5 Plan]: Git baseline keeps the 4 proposed commit groups provisionally, leaves `frontend design/` untouched, requires exact file-by-file diff review before staging, forbids broad staging commands (`git add .`/`-A`/`-u`), and avoids claiming a clean working tree while untouched files remain.
- [Stage 1.5 Plan]: New user-created matches and replay imports default to `PRIVATE`; publishing is an explicit authenticated owner action; canonical archive matches stay publicly readable; enforced in both backend services and PostgreSQL RLS.
- [Stage 1.5 Plan]: Separate Flyway DDL credentials and least-privilege `crickbro_app` (`NOBYPASSRLS`) runtime credentials; verify target Supabase custom-role provisioning and pooling behavior before implementation.
- [Stage 1.5 Plan]: Swagger UI and OpenAPI endpoints disabled by default in production/Supabase profiles while preserved in local/dev.
- [Stage 1.5 Plan]: Keep `package:flutter/material.dart` unchanged (SDK 3.50.2 lacks `package:material_ui`); do not mass-refactor 46 files for info notices.

### Pending Todos

- Pre-execution Task A: Inspect target Supabase JWT signing algorithm, JWKS, `iss`, `aud`, and key rotation behavior.
- Pre-execution Task B: Confirm Flutter accesses DB exclusively through Spring Boot (no direct PostgREST reads).
- Pre-execution Task C: Verify target Supabase custom-role provisioning (`crickbro_app`) and transaction-local `set_config` under actual pooling mode.
- Pre-execution Task D: Document legacy `owner_user_id IS NULL` record treatment and safe migration/isolation rules.
- Pre-execution Task E: Perform final exact file-by-file diff review across the 4 provisional commit groups before any staging.

### Blockers/Concerns

- Git working tree contains 32 modified tracked files, 12 untracked non-`.planning/` files, and 21 `.planning/` files (0 staged) on `HEAD d85dfe7`; Phase 1 gated on exact diff review (Task E) and explicit execution approval.
- Live remote Supabase project JWT config, `crickbro_app` role provisioning, and pooling mode (`5432` vs `6543` `prepareThreshold=0`) must be verified in Tasks A and C before Phase 3 execution.

## Deferred Items

| Category | Item | Status | Deferred At | Milestone |
|---|---|---|---|---|
| Database / Cricsheet | V6 canonical teams/venues/competitions, Super Overs, raw payloads, async ingestion | Deferred | 2026-12-10 | Stage 2 |
| ML Infrastructure | Python training pipeline, chronological splits, calibration, FastAPI/gRPC inference | Deferred | 2026-12-10 | Stage 2 |
| Media & AI External | LLM API, native STT/TTS, LiveKit/TURN WebRTC, Reel video CDN | Deferred | 2026-12-10 | Stage 2+ |

## Session Continuity

Last session: 2026-12-10 10:38
Stopped at: Stage 1.5 roadmap, requirements, threat model, migration strategy, and 9 phase plans prepared for user review; zero implementation changes executed.
Resume file: None
